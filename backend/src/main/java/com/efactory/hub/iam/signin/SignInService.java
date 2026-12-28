package com.efactory.hub.iam.signin;

import io.swagger.v3.oas.annotations.media.Schema;
import com.efactory.hub.iam.Audience;
import com.efactory.hub.iam.OtpChannel;
import com.efactory.hub.iam.RoleCatalogue;
import com.efactory.hub.iam.SignInStep;
import com.efactory.hub.iam.SignInStep.Step;
import com.efactory.hub.iam.account.AccountStatus;
import com.efactory.hub.iam.account.UserAccount;
import com.efactory.hub.iam.account.UserAccountRepository;
import com.efactory.hub.iam.internal.AuthMessages;
import com.efactory.hub.iam.internal.IamProperties;
import com.efactory.hub.iam.internal.SecretBox;
import com.efactory.hub.iam.signin.TokenService.IssuedTokens;
import com.efactory.hub.reporting.AuditTrail;
import com.efactory.hub.shared.security.SecureTokens;
import com.efactory.hub.shared.text.Normalise;
import com.efactory.hub.shared.web.BusinessException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Sign-in (NFR-02, ST-01.1, ST-01.2, ST-01.5): password, then a second step. Customers and vendors
 * get an OTP by the channel they choose (D-03). factoryHub staff use an authenticator app (TOTP) once
 * enrolled; roles that require two-factor must enrol before their first sign-in completes.
 */
@Service
public class SignInService {

    private static final int RECOVERY_CODES = 8;

    private final UserAccountRepository users;
    private final ChallengeRepository challenges;
    private final RecoveryCodeRepository recoveryCodes;
    private final PasswordEncoder passwords;
    private final RoleCatalogue catalogue;
    private final IamProperties properties;
    private final AuthMessages messages;
    private final SecretBox secretBox;
    private final TokenService tokens;
    private final AuditTrail audit;
    private final String dummyHash;

    SignInService(UserAccountRepository users, ChallengeRepository challenges, RecoveryCodeRepository recoveryCodes,
            PasswordEncoder passwords, RoleCatalogue catalogue, IamProperties properties, AuthMessages messages,
            SecretBox secretBox, TokenService tokens, AuditTrail audit) {
        this.users = users;
        this.challenges = challenges;
        this.recoveryCodes = recoveryCodes;
        this.passwords = passwords;
        this.catalogue = catalogue;
        this.properties = properties;
        this.messages = messages;
        this.secretBox = secretBox;
        this.tokens = tokens;
        this.audit = audit;
        this.dummyHash = passwords.encode(SecureTokens.random(16));
    }

    /** Step 1: email and password. Wrong passwords count towards the lockout (D-15). */
    @Transactional(noRollbackFor = BusinessException.class)
    public SignInStep login(String email, String password) {
        Instant now = Instant.now();
        UserAccount user = users.findByEmail(Normalise.email(email)).orElse(null);
        if (user == null || user.getPasswordHash() == null) {
            passwords.matches(password == null ? "" : password, dummyHash); // same timing as a real check
            throw invalidCredentials();
        }
        if (user.isLocked(now)) {
            throw new BusinessException("ACCOUNT_LOCKED", HttpStatus.LOCKED,
                    "Too many failed attempts. Try again after " + properties.lockout().lockDuration().toMinutes()
                            + " minutes or reset your password");
        }
        if (!passwords.matches(password == null ? "" : password, user.getPasswordHash())) {
            boolean locked = user.recordFailedLogin(properties.lockout().maxFailures(),
                    now.plus(properties.lockout().lockDuration()));
            audit.recordAs(user.getId(), locked ? "ACCOUNT_LOCKED" : "LOGIN_FAILED", "user_account", user.getId(),
                    user.getTenantId(), null, null);
            throw invalidCredentials();
        }
        if (user.getStatus() == AccountStatus.DEACTIVATED || user.getStatus() == AccountStatus.INVITED) {
            throw new BusinessException("ACCOUNT_DISABLED", HttpStatus.FORBIDDEN,
                    "This account is not active. Contact factoryHub");
        }
        user.recordSuccessfulPassword();
        return secondStep(user, null);
    }

    /** The second step for a user whose password (or sign-up form) has just been accepted. */
    @Transactional(noRollbackFor = BusinessException.class)
    public SignInStep secondStep(UserAccount user, OtpChannel requestedChannel) {
        Instant now = Instant.now();
        if (!properties.secondFactorEnabled()) {
            return toStep(challenges.save(new SignInChallenge(user.getId(), Step.NONE, now, challengeExpiry(now))), user);
        }
        if (user.getAudience() == Audience.FACTORY_HUB) {
            if (user.isTotpEnabled()) {
                return toStep(challenges.save(new SignInChallenge(user.getId(), Step.TOTP, now, challengeExpiry(now))), user);
            }
            if (catalogue.requiresTwoFactor(user.roleCodes())) {
                return toStep(challenges.save(new SignInChallenge(user.getId(), Step.TOTP_ENROLMENT, now,
                        challengeExpiry(now))), user);
            }
        }
        if (user.isOtpLocked(now)) {
            throw otpLocked();
        }
        OtpChannel channel = requestedChannel != null ? requestedChannel : user.getPreferredOtpChannel();
        if (!user.otpChannels().contains(channel)) {
            channel = OtpChannel.EMAIL;
        }
        SignInChallenge challenge = new SignInChallenge(user.getId(), Step.OTP, now, challengeExpiry(now));
        sendCode(challenge, user, channel, now);
        return toStep(challenges.save(challenge), user);
    }

    /** Sends a new code, on the same or the other channel. */
    @Transactional(noRollbackFor = BusinessException.class)
    public SignInStep resendOtp(UUID challengeId, OtpChannel channel) {
        Instant now = Instant.now();
        SignInChallenge challenge = activeChallenge(challengeId, Step.OTP, now);
        UserAccount user = users.findById(challenge.getUserId()).orElseThrow(SignInService::challengeInvalid);
        if (user.isOtpLocked(now)) {
            throw otpLocked();
        }
        if (challenge.getSends() >= properties.otp().maxSends()) {
            throw new BusinessException("OTP_SEND_LIMIT", HttpStatus.TOO_MANY_REQUESTS,
                    "Too many codes sent. Sign in again in a few minutes");
        }
        OtpChannel target = channel != null ? channel : challenge.getChannel();
        if (!user.otpChannels().contains(target)) {
            throw new BusinessException("OTP_CHANNEL_UNAVAILABLE", HttpStatus.BAD_REQUEST,
                    "No mobile number is on record for this account");
        }
        sendCode(challenge, user, target, now);
        return toStep(challenge, user);
    }

    /** Step 2 for OTP: a correct code verifies the channel used and starts the session. */
    @Transactional(noRollbackFor = BusinessException.class)
    public IssuedTokens verifyOtp(UUID challengeId, String code) {
        Instant now = Instant.now();
        SignInChallenge challenge = activeChallenge(challengeId, Step.OTP, now);
        UserAccount user = users.findById(challenge.getUserId()).orElseThrow(SignInService::challengeInvalid);
        if (user.isOtpLocked(now)) {
            throw otpLocked();
        }
        if (challenge.getCodeExpiresAt() == null || !challenge.getCodeExpiresAt().isAfter(now)) {
            throw new BusinessException("OTP_EXPIRED", HttpStatus.BAD_REQUEST, "The code has expired. Send a new one");
        }
        if (!SecureTokens.matches(challenge.getCodeHash(), codeHash(challengeId, code))) {
            failSecondStep(challenge, user, now);
        }
        challenge.complete(now);
        boolean wasPending = user.getStatus() == AccountStatus.PENDING_VERIFICATION;
        user.markVerified(challenge.getChannel(), now);
        audit.recordAs(user.getId(), wasPending ? "ACCOUNT_VERIFIED" : "SIGNED_IN", "user_account", user.getId(),
                user.getTenantId(), null, Map.of("channel", challenge.getChannel()));
        return tokens.startSession(user);
    }

    /**
     * Starts the session after the password (or sign-up) step when the second factor is switched off (D-75). The
     * challenge proves the password step passed; it works once and only while the switch is still off.
     */
    @Transactional(noRollbackFor = BusinessException.class)
    public IssuedTokens continueWithoutCode(UUID challengeId) {
        Instant now = Instant.now();
        SignInChallenge challenge = activeChallenge(challengeId, Step.NONE, now);
        if (properties.secondFactorEnabled()) {
            throw challengeInvalid();
        }
        UserAccount user = users.findById(challenge.getUserId()).orElseThrow(SignInService::challengeInvalid);
        if (user.getStatus() == AccountStatus.DEACTIVATED || user.getStatus() == AccountStatus.INVITED) {
            throw challengeInvalid();
        }
        challenge.complete(now);
        boolean wasPending = user.getStatus() == AccountStatus.PENDING_VERIFICATION;
        // The email address is already proven: sign-up and set-up start from a link sent to it.
        user.markVerified(OtpChannel.EMAIL, now);
        audit.recordAs(user.getId(), wasPending ? "ACCOUNT_VERIFIED" : "SIGNED_IN", "user_account", user.getId(),
                user.getTenantId(), null, Map.of("secondFactor", "off"));
        return tokens.startSession(user);
    }

    /** Staff who must use two-factor: creates a new authenticator secret to scan. */
    @Transactional
    public TotpEnrolment startTotpEnrolment(UUID challengeId) {
        Instant now = Instant.now();
        SignInChallenge challenge = activeChallenge(challengeId, Step.TOTP_ENROLMENT, now);
        UserAccount user = users.findById(challenge.getUserId()).orElseThrow(SignInService::challengeInvalid);
        byte[] secret = SecureTokens.randomBytes(Totp.SECRET_BYTES);
        challenge.setPendingSecretEnc(secretBox.encrypt(secret));
        String base32 = Totp.base32(secret);
        return new TotpEnrolment(base32, Totp.otpauthUri("factoryHub", user.getEmail(), base32));
    }

    /**
     * Step 2 for staff: an authenticator code, or a recovery code. On an enrolment challenge the first
     * correct code switches two-factor on and returns fresh recovery codes, shown once.
     */
    @Transactional(noRollbackFor = BusinessException.class)
    public TotpResult verifyTotp(UUID challengeId, String code) {
        Instant now = Instant.now();
        SignInChallenge challenge = challenges.findById(challengeId)
                .filter(c -> c.isActive(now) && (c.getKind() == Step.TOTP || c.getKind() == Step.TOTP_ENROLMENT))
                .orElseThrow(SignInService::challengeInvalid);
        UserAccount user = users.findById(challenge.getUserId()).orElseThrow(SignInService::challengeInvalid);
        if (user.isOtpLocked(now)) {
            throw otpLocked();
        }
        String entered = code == null ? "" : code.replaceAll("\\s", "");
        List<String> newRecoveryCodes = List.of();
        if (challenge.getKind() == Step.TOTP_ENROLMENT) {
            if (challenge.getPendingSecretEnc() == null) {
                throw new BusinessException("TOTP_NOT_STARTED", HttpStatus.BAD_REQUEST, "Set up the authenticator first");
            }
            long step = Totp.verify(secretBox.decrypt(challenge.getPendingSecretEnc()), entered, now);
            if (step < 0) {
                failSecondStep(challenge, user, now);
            }
            user.enableTotp(challenge.getPendingSecretEnc(), now);
            user.setTotpLastStep(step);
            newRecoveryCodes = issueRecoveryCodes(user.getId(), now);
            audit.recordAs(user.getId(), "TWO_FACTOR_ENABLED", "user_account", user.getId(), null, null, null);
        } else if (!acceptTotpOrRecoveryCode(user, entered, now)) {
            failSecondStep(challenge, user, now);
        }
        challenge.complete(now);
        // Staff reach this step only through an emailed link or a password, so the email is proven.
        user.markVerified(OtpChannel.EMAIL, now);
        audit.recordAs(user.getId(), "SIGNED_IN", "user_account", user.getId(), null, null, Map.of("method", "TOTP"));
        return new TotpResult(tokens.startSession(user), newRecoveryCodes);
    }

    private boolean acceptTotpOrRecoveryCode(UserAccount user, String entered, Instant now) {
        long step = Totp.verify(secretBox.decrypt(user.getTotpSecretEnc()), entered, now);
        if (step >= 0) {
            if (user.getTotpLastStep() != null && step <= user.getTotpLastStep()) {
                return false; // the same code may not be used twice
            }
            user.setTotpLastStep(step);
            return true;
        }
        String hash = SecureTokens.sha256(entered.toUpperCase(Locale.ROOT).replace("-", ""));
        for (RecoveryCode recovery : recoveryCodes.findByUserId(user.getId())) {
            if (recovery.isUnused() && SecureTokens.matches(recovery.getCodeHash(), hash)) {
                recovery.use(now);
                audit.recordAs(user.getId(), "RECOVERY_CODE_USED", "user_account", user.getId(), null, null, null);
                return true;
            }
        }
        return false;
    }

    private List<String> issueRecoveryCodes(UUID userId, Instant now) {
        recoveryCodes.deleteAllOfUser(userId);
        List<String> codes = new ArrayList<>();
        for (int i = 0; i < RECOVERY_CODES; i++) {
            String raw = SecureTokens.random(8).replaceAll("[^A-Za-z0-9]", "").toUpperCase(Locale.ROOT);
            String code = (raw + "XXXXXXXXXX").substring(0, 10);
            codes.add(code.substring(0, 5) + "-" + code.substring(5));
            recoveryCodes.save(new RecoveryCode(userId, SecureTokens.sha256(code), now));
        }
        return codes;
    }

    private void sendCode(SignInChallenge challenge, UserAccount user, OtpChannel channel, Instant now) {
        String code = SecureTokens.digits(properties.otp().length());
        challenge.newCode(channel, codeHash(challenge.getId(), code), now.plus(properties.otp().codeTtl()));
        if (channel == OtpChannel.MOBILE) {
            messages.otpBySms(user.getMobile(), code, properties.otp().codeTtl());
        } else {
            messages.otpByEmail(user.getEmail(), code, properties.otp().codeTtl());
        }
    }

    private void failSecondStep(SignInChallenge challenge, UserAccount user, Instant now) {
        int failures = challenge.recordFailure();
        if (failures >= properties.otp().maxAttempts()) {
            challenge.complete(now);
            user.setOtpLockedUntil(now.plus(properties.otp().lockDuration()));
            audit.recordAs(user.getId(), "SECOND_FACTOR_LOCKED", "user_account", user.getId(), user.getTenantId(),
                    null, null);
            throw otpLocked();
        }
        throw new BusinessException("CODE_INVALID", HttpStatus.BAD_REQUEST, "That code is not right. Try again");
    }

    private SignInChallenge activeChallenge(UUID challengeId, Step kind, Instant now) {
        return challenges.findById(challengeId)
                .filter(challenge -> challenge.getKind() == kind && challenge.isActive(now))
                .orElseThrow(SignInService::challengeInvalid);
    }

    private SignInStep toStep(SignInChallenge challenge, UserAccount user) {
        if (challenge.getKind() != Step.OTP) {
            return new SignInStep(challenge.getId(), challenge.getKind(), null, null, List.of());
        }
        String destination = challenge.getChannel() == OtpChannel.MOBILE ? user.getMobile() : user.getEmail();
        return new SignInStep(challenge.getId(), Step.OTP, challenge.getChannel(), Normalise.mask(destination),
                user.otpChannels());
    }

    private Instant challengeExpiry(Instant now) {
        return now.plus(properties.otp().challengeTtl());
    }

    private static String codeHash(UUID challengeId, String code) {
        return SecureTokens.sha256(challengeId + ":" + (code == null ? "" : code.trim()));
    }

    private static BusinessException invalidCredentials() {
        return new BusinessException("INVALID_CREDENTIALS", HttpStatus.UNAUTHORIZED, "Email or password is not right");
    }

    private BusinessException otpLocked() {
        return new BusinessException("CODE_LOCKED", HttpStatus.LOCKED, "Too many wrong codes. Try again after "
                + properties.otp().lockDuration().toMinutes() + " minutes");
    }

    private static BusinessException challengeInvalid() {
        return new BusinessException("SIGN_IN_EXPIRED", HttpStatus.BAD_REQUEST,
                "This sign-in has expired. Start again");
    }

    /** Authenticator set-up details, shown once. */
    @Schema(requiredProperties = {"secret", "otpauthUri"})
    public record TotpEnrolment(String secret, String otpauthUri) {
    }

    /** Session tokens, plus recovery codes when two-factor has just been switched on. */
    public record TotpResult(IssuedTokens tokens, List<String> recoveryCodes) {
    }
}

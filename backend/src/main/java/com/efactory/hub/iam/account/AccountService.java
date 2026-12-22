package com.efactory.hub.iam.account;

import com.efactory.hub.iam.OtpChannel;
import com.efactory.hub.iam.SignInStep;
import com.efactory.hub.iam.link.LinkPurpose;
import com.efactory.hub.iam.link.LinkService;
import com.efactory.hub.iam.link.RegistrationLink;
import com.efactory.hub.iam.signin.SignInService;
import com.efactory.hub.iam.signin.TokenService;
import com.efactory.hub.reporting.AuditTrail;
import com.efactory.hub.shared.text.Normalise;
import com.efactory.hub.shared.web.BusinessException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Set;

/** Setting a password from an emailed link: staff account set-up (ST-01.8) and password reset (ST-01.2). */
@Service
public class AccountService {

    private final LinkService links;
    private final UserAccountRepository users;
    private final PasswordPolicy passwordPolicy;
    private final PasswordEncoder passwords;
    private final SignInService signIn;
    private final TokenService tokens;
    private final AuditTrail audit;

    AccountService(LinkService links, UserAccountRepository users, PasswordPolicy passwordPolicy,
            PasswordEncoder passwords, SignInService signIn, TokenService tokens, AuditTrail audit) {
        this.links = links;
        this.users = users;
        this.passwordPolicy = passwordPolicy;
        this.passwords = passwords;
        this.signIn = signIn;
        this.tokens = tokens;
        this.audit = audit;
    }

    /**
     * A new staff member sets their password from the set-up link, then continues to the second step:
     * authenticator set-up where their role requires it, otherwise an email code.
     */
    @Transactional
    public SignInStep completeStaffSetUp(String token, String password, String mobile) {
        RegistrationLink link = links.requireValid(token, Set.of(LinkPurpose.STAFF_INVITATION));
        UserAccount user = users.findById(link.getUserId()).orElseThrow();
        if (user.getStatus() != AccountStatus.INVITED) {
            throw new BusinessException("LINK_INVALID", HttpStatus.NOT_FOUND, "This link is not valid");
        }
        passwordPolicy.check(password, user.getEmail());
        if (mobile != null && !mobile.isBlank()) {
            user.setMobile(Normalise.indianMobile(mobile));
        }
        user.setPasswordHash(passwords.encode(password));
        user.setStatus(AccountStatus.PENDING_VERIFICATION);
        links.consume(link.getId(), user.getId());
        audit.recordAs(user.getId(), "PASSWORD_SET", "user_account", user.getId(), null, null, null);
        return signIn.secondStep(user, OtpChannel.EMAIL);
    }

    /**
     * A customer or vendor user added by their company admin (ST-01.4) sets a password from the link and
     * chooses where their code goes (D-03). Opening the emailed link proves the email address.
     */
    @Transactional
    public SignInStep completeMemberSignUp(String token, String password, String mobile, OtpChannel channel) {
        RegistrationLink link = links.requireValid(token, Set.of(LinkPurpose.TEAM_INVITATION));
        UserAccount user = users.findById(link.getUserId()).orElseThrow();
        if (user.getStatus() != AccountStatus.INVITED) {
            throw new BusinessException("LINK_INVALID", HttpStatus.NOT_FOUND, "This link is not valid");
        }
        passwordPolicy.check(password, user.getEmail());
        if (mobile != null && !mobile.isBlank()) {
            user.setMobile(Normalise.indianMobile(mobile));
        }
        OtpChannel chosen = channel == null ? OtpChannel.EMAIL : channel;
        if (chosen == OtpChannel.MOBILE && user.getMobile() == null) {
            throw new BusinessException("MOBILE_REQUIRED", HttpStatus.BAD_REQUEST,
                    "Enter a mobile number to receive the code by SMS");
        }
        user.setPasswordHash(passwords.encode(password));
        user.setEmailVerifiedAt(java.time.Instant.now());
        user.setPreferredOtpChannel(chosen);
        user.setStatus(AccountStatus.PENDING_VERIFICATION);
        links.consume(link.getId(), user.getId());
        audit.recordAs(user.getId(), "PASSWORD_SET", "user_account", user.getId(), user.getTenantId(), null, null);
        return signIn.secondStep(user, chosen);
    }

    /** Sets a new password from a reset link; every session of the user ends and a lockout is lifted. */
    @Transactional
    public void completePasswordReset(String token, String password) {
        RegistrationLink link = links.requireValid(token, Set.of(LinkPurpose.PASSWORD_RESET));
        UserAccount user = users.findById(link.getUserId()).orElseThrow();
        if (user.getStatus() == AccountStatus.DEACTIVATED) {
            throw new BusinessException("LINK_INVALID", HttpStatus.NOT_FOUND, "This link is not valid");
        }
        passwordPolicy.check(password, user.getEmail());
        user.setPasswordHash(passwords.encode(password));
        user.recordSuccessfulPassword();
        links.consume(link.getId(), user.getId());
        tokens.endAllSessions(user.getId());
        audit.recordAs(user.getId(), "PASSWORD_RESET", "user_account", user.getId(), user.getTenantId(), null, null);
    }
}

package com.efactory.hub.iam.signin;

import com.efactory.hub.iam.account.AccountStatus;
import com.efactory.hub.iam.account.UserAccount;
import com.efactory.hub.iam.account.UserAccountRepository;
import com.efactory.hub.iam.internal.IamProperties;
import com.efactory.hub.iam.internal.JwtProperties;
import com.efactory.hub.iam.internal.SessionRevocation;
import com.efactory.hub.reporting.AuditTrail;
import com.efactory.hub.shared.persistence.Ids;
import com.efactory.hub.shared.security.CurrentActor;
import com.efactory.hub.shared.security.SecureTokens;
import com.efactory.hub.shared.web.BusinessException;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * Issues 15-minute access tokens (ES256 JWT) and rotating refresh tokens (architecture: auth).
 * A refresh token presented again after it was rotated is treated as stolen: the whole family and
 * the user's access tokens are revoked.
 */
@Service
public class TokenService {

    /** A second tab refreshing at the same moment is not theft; within this window the late call just fails. */
    private static final Duration ROTATION_GRACE = Duration.ofSeconds(30);

    private final JwtEncoder encoder;
    private final JwtProperties jwt;
    private final IamProperties properties;
    private final RefreshTokenRepository refreshTokens;
    private final UserAccountRepository users;
    private final SessionRevocation revocation;
    private final AuditTrail audit;

    TokenService(JwtEncoder encoder, JwtProperties jwt, IamProperties properties, RefreshTokenRepository refreshTokens,
            UserAccountRepository users, SessionRevocation revocation, AuditTrail audit) {
        this.encoder = encoder;
        this.jwt = jwt;
        this.properties = properties;
        this.refreshTokens = refreshTokens;
        this.users = users;
        this.revocation = revocation;
        this.audit = audit;
    }

    /** Starts a new session for a user who has just passed every sign-in step. */
    @Transactional
    public IssuedTokens startSession(UserAccount user) {
        Instant now = Instant.now();
        Instant absolute = now.plus(properties.session().refreshAbsoluteTimeout());
        String refresh = newRefreshToken(user.getId(), Ids.newId(), now, absolute);
        return new IssuedTokens(accessToken(user, now), jwt.accessTokenTtl().toSeconds(), refresh, absolute, user);
    }

    /** Exchanges a refresh token for a new access token and a new refresh token. */
    @Transactional(noRollbackFor = BusinessException.class)
    public IssuedTokens refresh(String rawRefreshToken) {
        Instant now = Instant.now();
        RefreshToken current = refreshTokens.findByTokenHash(SecureTokens.sha256(nullToEmpty(rawRefreshToken)))
                .orElseThrow(TokenService::sessionEnded);
        if (current.wasRotated() && !current.isUsable(now)) {
            if (current.getAbsoluteExpiresAt().isAfter(now) && rotatedLongAgo(current, now)) {
                refreshTokens.revokeFamily(current.getFamilyId(), now);
                revocation.revokeAccessTokens(current.getUserId());
                audit.recordAs(current.getUserId(), "REFRESH_TOKEN_REUSED", "user_account", current.getUserId(),
                        null, null, null);
            }
            throw sessionEnded();
        }
        if (!current.isUsable(now)) {
            throw sessionEnded();
        }
        UserAccount user = users.findById(current.getUserId()).orElseThrow(TokenService::sessionEnded);
        if (user.getStatus() != AccountStatus.ACTIVE) {
            refreshTokens.revokeFamily(current.getFamilyId(), now);
            throw sessionEnded();
        }
        current.rotate(now);
        String refresh = newRefreshToken(user.getId(), current.getFamilyId(), now, current.getAbsoluteExpiresAt());
        return new IssuedTokens(accessToken(user, now), jwt.accessTokenTtl().toSeconds(), refresh,
                current.getAbsoluteExpiresAt(), user);
    }

    /** Signs out one session. */
    @Transactional
    public void endSession(String rawRefreshToken) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
            return;
        }
        refreshTokens.findByTokenHash(SecureTokens.sha256(rawRefreshToken)).ifPresent(token -> {
            refreshTokens.revokeFamily(token.getFamilyId(), Instant.now());
            revocation.revokeAccessTokens(token.getUserId());
        });
    }

    /** Ends every session of a user (deactivation, role change, password reset). */
    @Transactional
    public void endAllSessions(UUID userId) {
        refreshTokens.revokeAllOfUser(userId, Instant.now());
        revocation.revokeAccessTokens(userId);
    }

    private String accessToken(UserAccount user, Instant now) {
        JwtClaimsSet.Builder claims = JwtClaimsSet.builder()
                .issuer(jwt.issuer())
                .subject(user.getId().toString())
                .id(UUID.randomUUID().toString())
                .issuedAt(now)
                .expiresAt(now.plus(jwt.accessTokenTtl()))
                .claim("roles", user.roleCodes().stream().sorted().toList())
                .claim("name", user.getDisplayName())
                .claim(CurrentActor.AUDIENCE_CLAIM, user.getAudience().name());
        if (user.getTenantId() != null) {
            claims.claim(CurrentActor.TENANT_CLAIM, user.getTenantId().toString());
        }
        JwsHeader header = JwsHeader.with(SignatureAlgorithm.ES256).build();
        return encoder.encode(JwtEncoderParameters.from(header, claims.build())).getTokenValue();
    }

    private String newRefreshToken(UUID userId, UUID familyId, Instant now, Instant absoluteExpiry) {
        String raw = SecureTokens.random(32);
        Instant idle = now.plus(properties.session().refreshIdleTimeout());
        refreshTokens.save(new RefreshToken(userId, familyId, SecureTokens.sha256(raw), now,
                idle.isBefore(absoluteExpiry) ? idle : absoluteExpiry, absoluteExpiry));
        return raw;
    }

    private static boolean rotatedLongAgo(RefreshToken token, Instant now) {
        return token.rotatedAtOrNull() == null || token.rotatedAtOrNull().plus(ROTATION_GRACE).isBefore(now);
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    private static BusinessException sessionEnded() {
        return new BusinessException("SESSION_ENDED", HttpStatus.UNAUTHORIZED, "Your session has ended. Sign in again");
    }

    /** Tokens for a signed-in user; the refresh token goes only into an HttpOnly cookie. */
    public record IssuedTokens(String accessToken, long expiresInSeconds, String refreshToken,
            Instant refreshExpiresAt, UserAccount user) {

        @Override
        public String toString() {
            return "IssuedTokens[user=" + user.getId() + "]";
        }
    }
}

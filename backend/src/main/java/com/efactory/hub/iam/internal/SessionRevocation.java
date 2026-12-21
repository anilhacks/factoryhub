package com.efactory.hub.iam.internal;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.UUID;

/**
 * Ends a user's sessions at once (deactivation, role change, password reset, stolen refresh token).
 * Refresh tokens are revoked in the database by the caller; access tokens, which live 15 minutes,
 * are rejected by this validator if issued before the revocation time kept in Redis.
 */
@Component
public class SessionRevocation implements OAuth2TokenValidator<Jwt> {

    private static final String KEY = "iam:revoked-before:";

    private final StringRedisTemplate redis;
    private final JwtProperties jwt;

    SessionRevocation(StringRedisTemplate redis, JwtProperties jwt) {
        this.redis = redis;
        this.jwt = jwt;
    }

    /** Access tokens issued for {@code userId} up to now stop working. */
    public void revokeAccessTokens(UUID userId) {
        redis.opsForValue().set(KEY + userId, String.valueOf(Instant.now().getEpochSecond()),
                jwt.accessTokenTtl().plusMinutes(1));
    }

    @Override
    public OAuth2TokenValidatorResult validate(Jwt token) {
        String revokedBefore = redis.opsForValue().get(KEY + token.getSubject());
        if (revokedBefore != null && token.getIssuedAt() != null
                && token.getIssuedAt().getEpochSecond() <= Long.parseLong(revokedBefore)) {
            return OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", "Session ended", null));
        }
        return OAuth2TokenValidatorResult.success();
    }
}

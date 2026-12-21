package com.efactory.hub.iam.internal;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

/**
 * Settings for platform-issued JWTs (prefix {@code factoryhub.iam.jwt}).
 *
 * @param issuer         {@code iss} claim written and required on every token
 * @param accessTokenTtl lifetime of an access token (architecture: 15 minutes)
 * @param keySource      where the ES256 signing key comes from: {@code generated} (local and tests only,
 *                       a new key at every start) or {@code kms} (production, to be built in ST-01.2)
 */
@Validated
@ConfigurationProperties("factoryhub.iam.jwt")
public record JwtProperties(@NotBlank String issuer, @NotNull Duration accessTokenTtl, @NotBlank String keySource) {
}

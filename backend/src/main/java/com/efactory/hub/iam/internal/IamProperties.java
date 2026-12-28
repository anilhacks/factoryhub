package com.efactory.hub.iam.internal;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

/**
 * Admin-configurable sign-in and registration rules (prefix {@code factoryhub.iam.policy}).
 * Defaults in application.yml follow decisions D-14 (password), D-15 (lockout) and D-16 (links).
 *
 * @param appBaseUrl    web app address used in emailed links, for example {@code https://app.efactory.in}
 * @param encryptionKey base64 AES-256 key for column-level encryption of TOTP secrets
 * @param secondFactorEnabled false skips every second step at sign-in and sign-up (emailed or SMS code and
 *                      authenticator, D-75); for demo and local environments only, never production (NFR-02)
 */
@Validated
@ConfigurationProperties("factoryhub.iam.policy")
public record IamProperties(
        @NotBlank String appBaseUrl,
        @NotBlank String encryptionKey,
        @Valid @NotNull Links links,
        @Valid @NotNull Password password,
        @Valid @NotNull Lockout lockout,
        @Valid @NotNull Otp otp,
        @Valid @NotNull Session session,
        @Valid @NotNull RateLimit rateLimit,
        @DefaultValue("true") boolean secondFactorEnabled) {

    /** Link lifetimes (NFR-13, D-16). */
    public record Links(@NotNull Duration selfRegistrationTtl, @NotNull Duration invitationTtl,
            @NotNull Duration passwordResetTtl) {
    }

    /** Password rule (D-14). */
    public record Password(@Min(8) int minLength, @Min(16) int maxLength) {
    }

    /** Failed-password lockout (D-15). */
    public record Lockout(@Min(1) int maxFailures, @NotNull Duration lockDuration) {
    }

    /** One-time codes (ST-01.1): 6 digits, valid 5 minutes, 5 wrong tries lock for 15 minutes. */
    public record Otp(@Min(4) int length, @NotNull Duration codeTtl, @NotNull Duration challengeTtl,
            @Min(1) int maxAttempts, @Min(1) int maxSends, @NotNull Duration lockDuration) {
    }

    /**
     * Sessions (NFR-02): refresh tokens end after {@code refreshIdleTimeout} without use and after
     * {@code refreshAbsoluteTimeout} in any case. The refresh token travels only in an HttpOnly cookie.
     */
    public record Session(@NotNull Duration refreshIdleTimeout, @NotNull Duration refreshAbsoluteTimeout,
            @NotBlank String cookieName, boolean cookieSecure) {
    }

    /** Requests for registration and password-reset links, per email and per IP address, per hour. */
    public record RateLimit(@Min(1) int linkRequestsPerEmailPerHour, @Min(1) int linkRequestsPerIpPerHour) {
    }
}

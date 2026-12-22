package com.efactory.hub.shared.security;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.Optional;
import java.util.UUID;

/**
 * Who is making the current request, read from the platform-issued JWT: {@code sub} is the user ID,
 * {@code tenant} the customer or vendor ID for external users.
 */
public final class CurrentActor {

    public static final String TENANT_CLAIM = "tenant";
    /** Kind of user: FACTORY_HUB, CUSTOMER, VENDOR or EXTERNAL. */
    public static final String AUDIENCE_CLAIM = "aud_type";

    private CurrentActor() {
    }

    public static Optional<UUID> userId() {
        return jwt().map(Jwt::getSubject).flatMap(CurrentActor::parseUuid);
    }

    public static Optional<UUID> tenantId() {
        return jwt().map(jwt -> jwt.getClaimAsString(TENANT_CLAIM)).flatMap(CurrentActor::parseUuid);
    }

    /** The caller's audience claim (FACTORY_HUB, CUSTOMER, VENDOR or EXTERNAL). */
    public static Optional<String> audience() {
        return jwt().map(jwt -> jwt.getClaimAsString(AUDIENCE_CLAIM));
    }

    /** The caller's IP address when running inside an HTTP request. */
    public static Optional<String> clientIp() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes) {
            return Optional.ofNullable(attributes.getRequest().getRemoteAddr());
        }
        return Optional.empty();
    }

    private static Optional<Jwt> jwt() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof Jwt jwt) {
            return Optional.of(jwt);
        }
        return Optional.empty();
    }

    private static Optional<UUID> parseUuid(String value) {
        if (value == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(UUID.fromString(value));
        } catch (IllegalArgumentException notAUuid) {
            return Optional.empty();
        }
    }
}

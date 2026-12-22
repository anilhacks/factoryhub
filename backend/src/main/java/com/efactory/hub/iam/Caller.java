package com.efactory.hub.iam;

import com.efactory.hub.iam.internal.CallerRoles;
import com.efactory.hub.shared.security.CurrentActor;
import com.efactory.hub.shared.web.BusinessException;
import org.springframework.http.HttpStatus;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The signed-in caller, for other modules: permissions from {@code roles.yml} and, for customer and
 * vendor users, their company. Every check fails closed with FORBIDDEN.
 */
public final class Caller {

    private Caller() {
    }

    public static Optional<UUID> userId() {
        return CurrentActor.userId();
    }

    public static UUID requireUserId() {
        return CurrentActor.userId().orElseThrow(Caller::forbidden);
    }

    public static boolean hasPermission(String permission) {
        return CallerRoles.hasPermission(permission);
    }

    public static boolean hasAnyPermission(Iterable<String> permissions) {
        for (String permission : permissions) {
            if (CallerRoles.hasPermission(permission)) {
                return true;
            }
        }
        return false;
    }

    public static void requirePermission(String permission) {
        if (!CallerRoles.hasPermission(permission)) {
            throw forbidden();
        }
    }

    public static void requireAnyPermission(String... permissions) {
        if (!hasAnyPermission(Set.of(permissions))) {
            throw forbidden();
        }
    }

    public static Set<String> permissions() {
        return CallerRoles.permissions();
    }

    public static Set<String> roles() {
        return CallerRoles.roles();
    }

    public static Optional<Audience> audience() {
        return CurrentActor.audience().flatMap(value -> {
            try {
                return Optional.of(Audience.valueOf(value));
            } catch (IllegalArgumentException unknown) {
                return Optional.empty();
            }
        });
    }

    public static boolean isStaff() {
        return audience().filter(Audience.FACTORY_HUB::equals).isPresent();
    }

    /** The caller's company if they are a user of the given audience, otherwise null. */
    public static UUID tenantOf(Audience audience) {
        if (audience().filter(audience::equals).isEmpty()) {
            return null;
        }
        return CurrentActor.tenantId().orElse(null);
    }

    /** The caller's company; FORBIDDEN unless they are a user of that audience. */
    public static UUID requireTenant(Audience audience) {
        UUID tenant = tenantOf(audience);
        if (tenant == null) {
            throw forbidden();
        }
        return tenant;
    }

    public static BusinessException forbidden() {
        return new BusinessException("FORBIDDEN", HttpStatus.FORBIDDEN, "You are not allowed to do this");
    }
}

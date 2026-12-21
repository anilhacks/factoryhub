package com.efactory.hub.iam;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import java.util.List;

/**
 * One entry of the static role catalogue in {@code roles.yml}.
 *
 * @param code              stable role code, for example {@code CUSTOMER_SUPER_ADMIN}; used in JWT claims
 * @param name              display name
 * @param audience          the kind of user that may hold the role
 * @param proposed          true while the role code awaits confirmation by factoryHub (O-13)
 * @param twoFactorRequired true if users with this role must sign in with TOTP (NFR-02)
 * @param grantableBy       role codes whose holders may assign this role to someone else
 * @param permissions       allowed actions as {@code resource:action}, see {@link Permissions}
 */
public record RoleDefinition(
        @NotBlank @Pattern(regexp = "[A-Z][A-Z0-9_]*") String code,
        @NotBlank String name,
        @NotNull Audience audience,
        boolean proposed,
        boolean twoFactorRequired,
        List<String> grantableBy,
        List<@Pattern(regexp = "[a-z][a-z-]*:[a-z][a-z-]*") String> permissions) {

    public RoleDefinition {
        grantableBy = grantableBy == null ? List.of() : List.copyOf(grantableBy);
        permissions = permissions == null ? List.of() : List.copyOf(permissions);
    }
}

package com.efactory.hub.iam;

import com.efactory.hub.iam.internal.RoleCatalogueProperties;
import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The fixed role catalogue (FR-RBAC-01). Roles are defined only in {@code roles.yml} and
 * changed through a reviewed release; there is no in-app role editor. The catalogue is
 * checked at start-up, and the application refuses to start if it is inconsistent.
 */
@Service
public class RoleCatalogue {

    private final Map<String, RoleDefinition> rolesByCode;
    private final List<RoleDefinition> ordered;

    public RoleCatalogue(RoleCatalogueProperties properties) {
        Map<String, RoleDefinition> byCode = new LinkedHashMap<>();
        for (RoleDefinition role : properties.roles()) {
            if (byCode.putIfAbsent(role.code(), role) != null) {
                throw new IllegalStateException("roles.yml: duplicate role code " + role.code());
            }
        }
        for (RoleDefinition role : byCode.values()) {
            for (String granter : role.grantableBy()) {
                if (!byCode.containsKey(granter)) {
                    throw new IllegalStateException(
                            "roles.yml: role " + role.code() + " is grantable by unknown role " + granter);
                }
            }
        }
        this.rolesByCode = Map.copyOf(byCode);
        this.ordered = List.copyOf(byCode.values());
    }

    /** All roles, in the order they appear in {@code roles.yml}. */
    public List<RoleDefinition> all() {
        return ordered;
    }

    public Optional<RoleDefinition> find(String code) {
        return Optional.ofNullable(rolesByCode.get(code));
    }

    public boolean exists(String code) {
        return rolesByCode.containsKey(code);
    }

    /** True if a user holding {@code granterRoles} may assign {@code roleCode} to another user. */
    public boolean canGrant(Collection<String> granterRoles, String roleCode) {
        RoleDefinition role = rolesByCode.get(roleCode);
        return role != null && role.grantableBy().stream().anyMatch(granterRoles::contains);
    }

    /** All permissions granted by the given roles; unknown role codes grant nothing. */
    public java.util.Set<String> permissionsOf(Collection<String> roleCodes) {
        return roleCodes.stream()
                .map(rolesByCode::get)
                .filter(java.util.Objects::nonNull)
                .flatMap(role -> role.permissions().stream())
                .collect(java.util.stream.Collectors.toUnmodifiableSet());
    }

    /** True if any of the given roles requires two-factor sign-in. */
    public boolean requiresTwoFactor(Collection<String> roleCodes) {
        return roleCodes.stream()
                .map(rolesByCode::get)
                .anyMatch(role -> role != null && role.twoFactorRequired());
    }
}

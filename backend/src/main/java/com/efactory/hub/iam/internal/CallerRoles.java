package com.efactory.hub.iam.internal;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Set;
import java.util.stream.Collectors;

/** Role codes and permissions of the signed-in caller, from their authorities. */
public final class CallerRoles {

    private CallerRoles() {
    }

    public static Set<String> roles() {
        return authorities("ROLE_");
    }

    public static Set<String> permissions() {
        return authorities("PERM_");
    }

    public static boolean hasPermission(String permission) {
        return authorities("PERM_").contains(permission);
    }

    private static Set<String> authorities(String prefix) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null) {
            return Set.of();
        }
        return authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .filter(authority -> authority.startsWith(prefix))
                .map(authority -> authority.substring(prefix.length()))
                .collect(Collectors.toUnmodifiableSet());
    }
}

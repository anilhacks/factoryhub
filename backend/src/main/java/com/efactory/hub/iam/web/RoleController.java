package com.efactory.hub.iam.web;

import com.efactory.hub.iam.Audience;
import com.efactory.hub.iam.RoleCatalogue;
import com.efactory.hub.iam.RoleDefinition;
import com.efactory.hub.shared.web.ApiPaths;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Tag(name = "Users and roles")
@RestController
@RequestMapping(ApiPaths.V1 + "/roles")
class RoleController {

    private static final String AUTHORITY_PREFIX = "ROLE_";

    private final RoleCatalogue catalogue;

    RoleController(RoleCatalogue catalogue) {
        this.catalogue = catalogue;
    }

    @Operation(operationId = "listRoles", summary = "Read the role catalogue",
            description = "factoryHub staff see every role; customer and vendor users see only the roles of their own "
                    + "company type. 'grantable' says whether the caller may assign the role to someone else.")
    @GetMapping
    List<RoleView> list(Authentication authentication) {
        Set<String> callerRoles = authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .filter(authority -> authority.startsWith(AUTHORITY_PREFIX))
                .map(authority -> authority.substring(AUTHORITY_PREFIX.length()))
                .collect(Collectors.toUnmodifiableSet());
        Set<Audience> callerAudiences = callerRoles.stream()
                .flatMap(code -> catalogue.find(code).stream())
                .map(RoleDefinition::audience)
                .collect(Collectors.toUnmodifiableSet());
        boolean staff = callerAudiences.contains(Audience.FACTORY_HUB);

        return catalogue.all().stream()
                .filter(role -> staff || callerAudiences.contains(role.audience()))
                .map(role -> new RoleView(role.code(), role.name(), role.audience(), role.proposed(),
                        catalogue.canGrant(callerRoles, role.code())))
                .toList();
    }

    @Schema(requiredProperties = {"code", "name", "audience", "proposed", "grantable"})
    record RoleView(String code, String name, Audience audience, boolean proposed, boolean grantable) {
    }
}

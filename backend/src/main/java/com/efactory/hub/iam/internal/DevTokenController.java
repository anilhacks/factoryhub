package com.efactory.hub.iam.internal;

import com.efactory.hub.iam.Audience;
import com.efactory.hub.iam.RoleCatalogue;
import com.efactory.hub.iam.RoleDefinition;
import com.efactory.hub.shared.security.CurrentActor;
import com.efactory.hub.shared.web.ApiPaths;
import com.efactory.hub.shared.web.BusinessException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Developer sign-in: issues a short-lived token for chosen catalogue roles so portals can be built
 * before real sign-in (ST-01.2). Exists only with the local profile AND the generated signing key,
 * so it can never be active in staging or production.
 */
@Tag(name = "Developer sign-in (local only)")
@Profile("local")
@ConditionalOnProperty(name = "factoryhub.iam.jwt.key-source", havingValue = "generated")
@RestController
@RequestMapping(ApiPaths.V1 + "/auth/dev-token")
class DevTokenController {

    static final String TENANT_CLAIM = "tenant";

    private final RoleCatalogue catalogue;
    private final JwtEncoder encoder;
    private final JwtProperties properties;

    DevTokenController(RoleCatalogue catalogue, JwtEncoder encoder, JwtProperties properties) {
        this.catalogue = catalogue;
        this.encoder = encoder;
        this.properties = properties;
    }

    @Operation(operationId = "issueDevToken", summary = "Issue a developer token (local profile only)")
    @PostMapping
    DevTokenResponse issue(@Valid @RequestBody DevTokenRequest request) {
        List<RoleDefinition> roles = request.roles().stream()
                .map(code -> catalogue.find(code).orElseThrow(() -> new BusinessException(
                        "ROLE_UNKNOWN", HttpStatus.BAD_REQUEST, "Unknown role code " + code)))
                .toList();
        Set<Audience> audiences = roles.stream().map(RoleDefinition::audience).collect(Collectors.toSet());
        if (audiences.size() > 1) {
            throw new BusinessException("ROLE_AUDIENCE_MIXED", HttpStatus.BAD_REQUEST,
                    "A user holds roles of one audience only");
        }
        boolean external = audiences.contains(Audience.CUSTOMER) || audiences.contains(Audience.VENDOR);
        String tenant = request.tenantId() == null || request.tenantId().isBlank() ? null : request.tenantId().trim();
        if (external && tenant == null) {
            throw new BusinessException("TENANT_REQUIRED", HttpStatus.BAD_REQUEST,
                    "Customer and vendor users need a customer or vendor ID");
        }

        Instant now = Instant.now();
        List<String> codes = roles.stream().map(RoleDefinition::code).toList();
        JwtClaimsSet.Builder claims = JwtClaimsSet.builder()
                .issuer(properties.issuer())
                // A UUID subject and the audience claim, like a real token, so screens that need the
                // caller's user ID (uploads, tasks) or company work with a developer token too.
                .subject(UUID.randomUUID().toString())
                .issuedAt(now)
                .expiresAt(now.plus(properties.accessTokenTtl()))
                .claim(SecurityConfig.ROLES_CLAIM, codes)
                .claim(CurrentActor.AUDIENCE_CLAIM, audiences.iterator().next().name());
        if (external) {
            claims.claim(TENANT_CLAIM, tenant);
        }
        JwsHeader header = JwsHeader.with(SignatureAlgorithm.ES256).build();
        String token = encoder.encode(JwtEncoderParameters.from(header, claims.build())).getTokenValue();
        return new DevTokenResponse(token, codes, external ? tenant : null, properties.accessTokenTtl().toSeconds());
    }

    record DevTokenRequest(@NotEmpty List<String> roles, String tenantId) {
    }

    @Schema(requiredProperties = {"accessToken", "roles", "expiresInSeconds"})
    record DevTokenResponse(String accessToken, List<String> roles, String tenantId, long expiresInSeconds) {
    }
}

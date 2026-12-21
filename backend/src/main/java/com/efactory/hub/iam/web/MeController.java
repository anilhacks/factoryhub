package com.efactory.hub.iam.web;

import com.efactory.hub.iam.Audience;
import com.efactory.hub.iam.account.AccountStatus;
import com.efactory.hub.iam.account.UserAccount;
import com.efactory.hub.iam.account.UserAccountRepository;
import com.efactory.hub.shared.security.CurrentActor;
import com.efactory.hub.shared.web.ApiPaths;
import com.efactory.hub.shared.web.BusinessException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@Tag(name = "Users and roles")
@RestController
@RequestMapping(ApiPaths.V1 + "/me")
class MeController {

    private final UserAccountRepository users;

    MeController(UserAccountRepository users) {
        this.users = users;
    }

    @Operation(operationId = "getMe", summary = "The signed-in user")
    @GetMapping
    @Transactional(readOnly = true)
    MeView me() {
        UUID userId = CurrentActor.userId().orElseThrow(MeController::notFound);
        return users.findById(userId).map(MeController::view).orElseThrow(MeController::notFound);
    }

    static MeView view(UserAccount user) {
        return new MeView(user.getId(), user.getEmail(), user.getDisplayName(), user.getAudience(),
                user.getTenantId(), user.getStatus(), user.roleCodes().stream().sorted().toList(),
                user.isMobileVerified(), user.isTotpEnabled());
    }

    private static BusinessException notFound() {
        return new BusinessException("USER_NOT_FOUND", HttpStatus.NOT_FOUND, "User not found");
    }

    @Schema(requiredProperties = {"id", "email", "displayName", "audience", "status", "roles", "mobileVerified",
            "twoFactorEnabled"})
    record MeView(UUID id, String email, String displayName, Audience audience, UUID tenantId, AccountStatus status,
            List<String> roles, boolean mobileVerified, boolean twoFactorEnabled) {
    }
}

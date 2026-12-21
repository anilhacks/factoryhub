package com.efactory.hub.iam.web;

import com.efactory.hub.iam.account.StaffUserService;
import com.efactory.hub.iam.account.StaffUserService.NewStaffUser;
import com.efactory.hub.iam.account.StaffUserService.StaffUserView;
import com.efactory.hub.shared.web.ApiPaths;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/** factoryHub staff accounts (ST-01.8). Every action needs staff-user:manage. */
@Tag(name = "Users and roles")
@RestController
@RequestMapping(ApiPaths.V1 + "/staff-users")
class StaffUserController {

    private final StaffUserService staffUsers;

    StaffUserController(StaffUserService staffUsers) {
        this.staffUsers = staffUsers;
    }

    @Operation(operationId = "listStaffUsers", summary = "factoryHub staff users")
    @GetMapping
    List<StaffUserView> list() {
        return staffUsers.list();
    }

    @Operation(operationId = "createStaffUser", summary = "Create a staff user and email them a set-up link")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    StaffUserView create(@Valid @RequestBody CreateStaffUserRequest request) {
        return staffUsers.create(new NewStaffUser(request.email(), request.displayName(), request.mobile(),
                request.roles()));
    }

    @Operation(operationId = "setStaffUserRoles", summary = "Replace a staff user's roles; their sessions end")
    @PutMapping("/{id}/roles")
    StaffUserView setRoles(@PathVariable UUID id, @Valid @RequestBody RolesRequest request) {
        return staffUsers.setRoles(id, request.roles());
    }

    @Operation(operationId = "deactivateStaffUser", summary = "Deactivate a staff user; their sessions end")
    @PostMapping("/{id}/deactivate")
    StaffUserView deactivate(@PathVariable UUID id) {
        return staffUsers.setActive(id, false);
    }

    @Operation(operationId = "reactivateStaffUser", summary = "Reactivate a staff user")
    @PostMapping("/{id}/reactivate")
    StaffUserView reactivate(@PathVariable UUID id) {
        return staffUsers.setActive(id, true);
    }

    @Operation(operationId = "resendStaffSetUpLink", summary = "Send a new set-up link")
    @PostMapping("/{id}/resend-link")
    StaffUserView resendLink(@PathVariable UUID id) {
        return staffUsers.resendSetUpLink(id);
    }

    record CreateStaffUserRequest(@NotBlank @Email @Size(max = 254) String email,
            @NotBlank @Size(max = 120) String displayName, @Size(max = 20) String mobile,
            @NotEmpty List<@NotBlank String> roles) {
    }

    record RolesRequest(@NotEmpty List<@NotBlank String> roles) {
    }
}

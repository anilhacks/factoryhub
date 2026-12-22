package com.efactory.hub.iam.web;

import com.efactory.hub.iam.account.TeamService;
import com.efactory.hub.iam.account.TeamService.AssignableRole;
import com.efactory.hub.iam.account.TeamService.TeamMemberView;
import com.efactory.hub.shared.web.ApiPaths;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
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

/** Users of the caller's own customer or vendor company (ST-01.4). Every action needs team:manage. */
@Tag(name = "Users and roles")
@RestController
@RequestMapping(ApiPaths.V1 + "/team")
class TeamController {

    private final TeamService team;

    TeamController(TeamService team) {
        this.team = team;
    }

    @Operation(operationId = "listTeam", summary = "Users of my company")
    @GetMapping
    List<TeamMemberView> list() {
        return team.list();
    }

    @Operation(operationId = "listAssignableRoles", summary = "Roles I may give to users of my company")
    @GetMapping("/roles")
    List<AssignableRole> roles() {
        return team.assignableRoles();
    }

    @Operation(operationId = "inviteTeamMember", summary = "Add a user to my company and email them a set-up link")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    TeamMemberView invite(@Valid @RequestBody InviteRequest request) {
        return team.invite(request.email(), request.displayName(), request.mobile(), request.role());
    }

    @Operation(operationId = "setTeamMemberRole", summary = "Change a user's role; their sessions end")
    @PutMapping("/{id}/role")
    TeamMemberView setRole(@PathVariable UUID id, @Valid @RequestBody RoleRequest request) {
        return team.setRole(id, request.role());
    }

    @Operation(operationId = "deactivateTeamMember", summary = "Deactivate a user; their sessions end")
    @PostMapping("/{id}/deactivate")
    TeamMemberView deactivate(@PathVariable UUID id) {
        return team.setActive(id, false);
    }

    @Operation(operationId = "reactivateTeamMember", summary = "Reactivate a user")
    @PostMapping("/{id}/reactivate")
    TeamMemberView reactivate(@PathVariable UUID id) {
        return team.setActive(id, true);
    }

    @Operation(operationId = "resendTeamLink", summary = "Send a new set-up link")
    @PostMapping("/{id}/resend-link")
    TeamMemberView resend(@PathVariable UUID id) {
        return team.resendLink(id);
    }

    record InviteRequest(@NotBlank @Email @Size(max = 254) String email, @NotBlank @Size(max = 120) String displayName,
            @Size(max = 20) String mobile, @NotBlank String role) {
    }

    record RoleRequest(@NotBlank String role) {
    }
}

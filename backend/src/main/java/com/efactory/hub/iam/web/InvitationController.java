package com.efactory.hub.iam.web;

import com.efactory.hub.iam.Audience;
import com.efactory.hub.iam.link.InvitationService;
import com.efactory.hub.iam.link.InvitationService.InvitationView;
import com.efactory.hub.iam.link.InvitationService.NewInvitation;
import com.efactory.hub.shared.web.ApiPaths;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@Tag(name = "Invitations")
@RestController
@RequestMapping(ApiPaths.V1 + "/invitations")
class InvitationController {

    private final InvitationService invitations;

    InvitationController(InvitationService invitations) {
        this.invitations = invitations;
    }

    @Operation(operationId = "createInvitation", summary = "Invite a customer or vendor to register",
            description = "Needs invitation:customer or invitation:vendor. possibleDuplicate is set when a company "
                    + "with a similar name already exists.")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    InvitationView create(@Valid @RequestBody CreateInvitationRequest request) {
        return invitations.create(new NewInvitation(request.audience(), request.companyName(), request.contactName(),
                request.email(), request.mobile(), request.gstin()));
    }

    @Operation(operationId = "listInvitations", summary = "Invitations the caller may see, newest first")
    @GetMapping
    List<InvitationView> list() {
        return invitations.list();
    }

    @Operation(operationId = "resendInvitation", summary = "Send a new link; the old one stops working")
    @PostMapping("/{id}/resend")
    InvitationView resend(@PathVariable UUID id) {
        return invitations.resend(id);
    }

    @Operation(operationId = "cancelInvitation", summary = "Cancel an invitation; its link stops working")
    @PostMapping("/{id}/cancel")
    InvitationView cancel(@PathVariable UUID id) {
        return invitations.cancel(id);
    }

    record CreateInvitationRequest(@NotNull Audience audience, @NotBlank @Size(max = 200) String companyName,
            @NotBlank @Size(max = 120) String contactName, @NotBlank @Email @Size(max = 254) String email,
            @Size(max = 20) String mobile, @Size(max = 15) String gstin) {
    }
}

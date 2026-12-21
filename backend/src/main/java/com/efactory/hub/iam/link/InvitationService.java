package com.efactory.hub.iam.link;

import io.swagger.v3.oas.annotations.media.Schema;
import com.efactory.hub.iam.Audience;
import com.efactory.hub.iam.CompanyDuplicateCheck;
import com.efactory.hub.iam.Permissions;
import com.efactory.hub.iam.account.UserAccount;
import com.efactory.hub.iam.account.UserAccountRepository;
import com.efactory.hub.iam.internal.AuthMessages;
import com.efactory.hub.iam.internal.CallerRoles;
import com.efactory.hub.iam.internal.IamProperties;
import com.efactory.hub.reporting.AuditTrail;
import com.efactory.hub.shared.security.CurrentActor;
import com.efactory.hub.shared.text.Normalise;
import com.efactory.hub.shared.verification.TaxIdFormats;
import com.efactory.hub.shared.web.BusinessException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Invitations to register (FR-CO-01a, FR-VO-01a, ST-01.7). Sales invite customers, Vendor Management
 * invites vendors; the invitee receives an emailed registration link valid for 7 days (D-16).
 */
@Service
public class InvitationService {

    private final InvitationRepository invitations;
    private final UserAccountRepository users;
    private final LinkService links;
    private final List<CompanyDuplicateCheck> duplicateChecks;
    private final IamProperties properties;
    private final AuthMessages messages;
    private final AuditTrail audit;

    InvitationService(InvitationRepository invitations, UserAccountRepository users, LinkService links,
            List<CompanyDuplicateCheck> duplicateChecks, IamProperties properties, AuthMessages messages,
            AuditTrail audit) {
        this.invitations = invitations;
        this.users = users;
        this.links = links;
        this.duplicateChecks = duplicateChecks;
        this.properties = properties;
        this.messages = messages;
        this.audit = audit;
    }

    /**
     * Sends an invitation. Blocked when the email already has an account or an open invitation, or
     * when an existing company matches exactly (same GSTIN or mobile). A likely match (similar
     * name) is allowed and reported back as {@code possibleDuplicate}.
     */
    @Transactional
    public InvitationView create(NewInvitation request) {
        Audience audience = request.audience();
        requireCanInvite(audience);
        String email = Normalise.email(request.email());
        String mobile = blankToNull(request.mobile()) == null ? null : Normalise.indianMobile(request.mobile());
        String gstin = blankToNull(request.gstin()) == null ? null : request.gstin().trim().toUpperCase(Locale.ROOT);
        if (gstin != null && !TaxIdFormats.isValidGstin(gstin)) {
            throw new BusinessException("GSTIN_INVALID", HttpStatus.BAD_REQUEST, "Enter a valid 15-character GSTIN");
        }
        String companyName = required(request.companyName(), "Company name");
        String contactName = required(request.contactName(), "Contact name");

        if (users.existsByEmail(email)) {
            throw new BusinessException("EMAIL_ALREADY_REGISTERED", HttpStatus.CONFLICT,
                    "This email already has an factoryHub account");
        }
        Instant now = Instant.now();
        boolean openInvitation = invitations.findByEmailAndStatusIn(email,
                        List.of(InvitationStatus.SENT, InvitationStatus.OPENED)).stream()
                .anyMatch(invitation -> invitation.isAwaitingRegistration(now));
        if (openInvitation) {
            throw new BusinessException("INVITATION_EXISTS", HttpStatus.CONFLICT,
                    "This email already has an open invitation. Resend it instead");
        }
        Optional<CompanyDuplicateCheck.Finding> finding = duplicateChecks.stream()
                .filter(check -> check.audience() == audience)
                .map(check -> check.find(companyName, mobile, gstin))
                .flatMap(Optional::stream)
                .findFirst();
        if (finding.isPresent() && finding.get().exact()) {
            throw new BusinessException("DUPLICATE_COMPANY", HttpStatus.CONFLICT, finding.get().reason());
        }

        UUID inviterId = callerId();
        Duration ttl = properties.links().invitationTtl();
        Invitation invitation = invitations.save(new Invitation(audience, companyName, contactName, email, mobile,
                gstin, inviterId, now.plus(ttl)));
        send(invitation, ttl);
        audit.record("INVITATION_SENT", "invitation", invitation.getId(), null, null, invitation.auditView());
        return view(invitation, now, finding.map(CompanyDuplicateCheck.Finding::reason).orElse(null));
    }

    /** Invitations the caller may see: customer, vendor or both, newest first. */
    @Transactional(readOnly = true)
    public List<InvitationView> list() {
        List<Audience> audiences = new ArrayList<>();
        if (CallerRoles.hasPermission(Permissions.INVITATION_CUSTOMER)) {
            audiences.add(Audience.CUSTOMER);
        }
        if (CallerRoles.hasPermission(Permissions.INVITATION_VENDOR)) {
            audiences.add(Audience.VENDOR);
        }
        if (audiences.isEmpty()) {
            throw forbidden();
        }
        Instant now = Instant.now();
        return invitations.findByAudienceInOrderByCreatedAtDesc(audiences).stream()
                .map(invitation -> view(invitation, now, null))
                .toList();
    }

    /** Sends a new link (the old one stops working) and restarts the 7-day validity. */
    @Transactional
    public InvitationView resend(UUID invitationId) {
        Invitation invitation = find(invitationId);
        requireCanInvite(invitation.getAudience());
        if (invitation.getStatus() == InvitationStatus.REGISTERED || invitation.getStatus() == InvitationStatus.CANCELLED) {
            throw new BusinessException("INVITATION_CLOSED", HttpStatus.CONFLICT,
                    "This invitation is " + invitation.getStatus().name().toLowerCase(Locale.ROOT));
        }
        if (users.existsByEmail(invitation.getEmail())) {
            throw new BusinessException("EMAIL_ALREADY_REGISTERED", HttpStatus.CONFLICT,
                    "This email already has an factoryHub account");
        }
        Instant now = Instant.now();
        Map<String, Object> before = invitation.auditView();
        Duration ttl = properties.links().invitationTtl();
        invitation.resent(now.plus(ttl));
        send(invitation, ttl);
        audit.record("INVITATION_RESENT", "invitation", invitation.getId(), null, before, invitation.auditView());
        return view(invitation, now, null);
    }

    @Transactional
    public InvitationView cancel(UUID invitationId) {
        Invitation invitation = find(invitationId);
        requireCanInvite(invitation.getAudience());
        if (invitation.getStatus() == InvitationStatus.REGISTERED) {
            throw new BusinessException("INVITATION_CLOSED", HttpStatus.CONFLICT,
                    "The invitee has already registered");
        }
        Map<String, Object> before = invitation.auditView();
        invitation.cancel();
        links.supersedeInvitationLinks(invitation.getId());
        audit.record("INVITATION_CANCELLED", "invitation", invitation.getId(), null, before, invitation.auditView());
        return view(invitation, Instant.now(), null);
    }

    private void send(Invitation invitation, Duration ttl) {
        String token = links.issue(LinkPurpose.INVITATION, invitation.getAudience(), invitation.getEmail(),
                invitation.getId(), null, ttl);
        String inviterName = users.findById(invitation.getInvitedBy()).map(UserAccount::getDisplayName)
                .orElse("factoryHub");
        messages.invitation(invitation.getEmail(), invitation.getAudience(), invitation.getContactName(),
                invitation.getCompanyName(), inviterName, token, ttl);
    }

    private Invitation find(UUID invitationId) {
        return invitations.findById(invitationId).orElseThrow(() -> new BusinessException("INVITATION_NOT_FOUND",
                HttpStatus.NOT_FOUND, "Invitation not found"));
    }

    private static void requireCanInvite(Audience audience) {
        String permission = switch (audience) {
            case CUSTOMER -> Permissions.INVITATION_CUSTOMER;
            case VENDOR -> Permissions.INVITATION_VENDOR;
            default -> throw new BusinessException("AUDIENCE_INVALID", HttpStatus.BAD_REQUEST,
                    "Only customers and vendors are invited; staff accounts are created under Users");
        };
        if (!CallerRoles.hasPermission(permission)) {
            throw forbidden();
        }
    }

    private static UUID callerId() {
        return CurrentActor.userId().orElseThrow(InvitationService::forbidden);
    }

    private static InvitationView view(Invitation invitation, Instant now, String possibleDuplicate) {
        return new InvitationView(invitation.getId(), invitation.getAudience(), invitation.getCompanyName(),
                invitation.getContactName(), invitation.getEmail(), invitation.getMobile(), invitation.getGstin(),
                invitation.effectiveStatus(now), invitation.getExpiresAt(), invitation.getCreatedAt(),
                invitation.getInvitedBy(), possibleDuplicate);
    }

    private static String required(String value, String label) {
        String trimmed = blankToNull(value);
        if (trimmed == null) {
            throw new BusinessException("FIELD_REQUIRED", HttpStatus.BAD_REQUEST, label + " is required");
        }
        return trimmed;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static BusinessException forbidden() {
        return new BusinessException("FORBIDDEN", HttpStatus.FORBIDDEN, "You are not allowed to do this");
    }

    /** What the inviter enters. Mobile and GSTIN are optional; the invitee confirms them at sign-up. */
    public record NewInvitation(Audience audience, String companyName, String contactName, String email,
            String mobile, String gstin) {
    }

    /**
     * @param possibleDuplicate set only on create, when a company with a similar name exists
     */
    @Schema(requiredProperties = {"id", "audience", "companyName", "contactName", "email", "status", "expiresAt",
            "createdAt", "invitedBy"})
    public record InvitationView(UUID id, Audience audience, String companyName, String contactName, String email,
            String mobile, String gstin, InvitationStatus status, Instant expiresAt, Instant createdAt,
            UUID invitedBy, String possibleDuplicate) {
    }
}

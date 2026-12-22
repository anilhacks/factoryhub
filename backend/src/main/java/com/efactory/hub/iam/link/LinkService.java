package com.efactory.hub.iam.link;

import io.swagger.v3.oas.annotations.media.Schema;
import com.efactory.hub.iam.Audience;
import com.efactory.hub.iam.LinkClaim;
import com.efactory.hub.iam.account.UserAccountRepository;
import com.efactory.hub.iam.internal.AuthMessages;
import com.efactory.hub.iam.internal.IamProperties;
import com.efactory.hub.iam.internal.RateLimiter;
import com.efactory.hub.reporting.AuditTrail;
import com.efactory.hub.shared.security.SecureTokens;
import com.efactory.hub.shared.text.Normalise;
import com.efactory.hub.shared.web.BusinessException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Single-use emailed links (NFR-13): self-registration (FR-CO-01, FR-VO-01), invitations
 * (FR-CO-01a, FR-VO-01a), staff account set-up (ST-01.8) and password reset (ST-01.2).
 * Only the SHA-256 of a token is stored; a new link for the same purpose replaces the old one.
 */
@Service
public class LinkService {

    private static final Duration HOUR = Duration.ofHours(1);

    private final RegistrationLinkRepository links;
    private final InvitationRepository invitations;
    private final UserAccountRepository users;
    private final IamProperties properties;
    private final AuthMessages messages;
    private final RateLimiter rateLimiter;
    private final AuditTrail audit;

    LinkService(RegistrationLinkRepository links, InvitationRepository invitations, UserAccountRepository users,
            IamProperties properties, AuthMessages messages, RateLimiter rateLimiter, AuditTrail audit) {
        this.links = links;
        this.invitations = invitations;
        this.users = users;
        this.properties = properties;
        this.messages = messages;
        this.rateLimiter = rateLimiter;
        this.audit = audit;
    }

    /**
     * Public "register" page: emails a link. The answer is the same whether or not the email is
     * already registered (an existing user gets a "you already have an account" email instead),
     * so the page cannot be used to find out who has an account.
     */
    @Transactional
    public void requestSelfRegistration(String rawEmail, Audience audience, String clientIp) {
        if (audience != Audience.CUSTOMER && audience != Audience.VENDOR) {
            throw new BusinessException("AUDIENCE_INVALID", HttpStatus.BAD_REQUEST,
                    "Choose customer or vendor registration");
        }
        String email = Normalise.email(rawEmail);
        checkRate(email, clientIp);
        if (users.existsByEmail(email)) {
            messages.alreadyRegistered(email);
            return;
        }
        Duration ttl = properties.links().selfRegistrationTtl();
        String token = issue(LinkPurpose.SELF_REGISTRATION, audience, email, null, null, ttl);
        messages.registrationLink(email, audience, token, ttl);
    }

    /** Forgot password: emails a reset link if an active or pending account has this email. Same answer either way. */
    @Transactional
    public void requestPasswordReset(String rawEmail, String clientIp) {
        String email = Normalise.email(rawEmail);
        checkRate(email, clientIp);
        users.findByEmail(email)
                .filter(user -> user.getPasswordHash() != null)
                .filter(user -> user.getStatus() != com.efactory.hub.iam.account.AccountStatus.DEACTIVATED)
                .ifPresent(user -> {
                    Duration ttl = properties.links().passwordResetTtl();
                    String token = issue(LinkPurpose.PASSWORD_RESET, user.getAudience(), user.getEmail(), null,
                            user.getId(), ttl);
                    messages.passwordReset(user.getEmail(), token, ttl);
                    audit.recordSystem("PASSWORD_RESET_REQUESTED", "user_account", user.getId(), user.getTenantId(),
                            null, null);
                });
    }

    /**
     * Creates a link and returns its raw token, to be emailed once. Older open links for the same
     * purpose and email (or invitation, or user) stop working.
     */
    @Transactional
    public String issue(LinkPurpose purpose, Audience audience, String email, UUID invitationId, UUID userId,
            Duration ttl) {
        Instant now = Instant.now();
        if (invitationId != null) {
            links.findOpenByInvitation(invitationId).forEach(link -> link.supersede(now));
        } else if (userId != null) {
            links.findOpenByUserAndPurpose(userId, purpose).forEach(link -> link.supersede(now));
        } else {
            links.findOpenByEmailAndPurpose(email, purpose).forEach(link -> link.supersede(now));
        }
        String token = SecureTokens.random(32);
        RegistrationLink link = links.save(new RegistrationLink(SecureTokens.sha256(token), purpose, audience, email,
                invitationId, userId, now, now.plus(ttl)));
        audit.record("LINK_ISSUED", "registration_link", link.getId(), null, null,
                Map.of("purpose", purpose, "audience", audience, "email", email, "expiresAt", link.getExpiresAt()));
        return token;
    }

    /** Stops every open link of an invitation (cancel, resend). */
    @Transactional
    public void supersedeInvitationLinks(UUID invitationId) {
        Instant now = Instant.now();
        links.findOpenByInvitation(invitationId).forEach(link -> link.supersede(now));
    }

    /** Stops every open link of a user for one purpose. */
    @Transactional
    public void supersedeUserLinks(UUID userId, LinkPurpose purpose) {
        Instant now = Instant.now();
        links.findOpenByUserAndPurpose(userId, purpose).forEach(link -> link.supersede(now));
    }

    /**
     * The sign-up page opening a link: returns what the form needs and records that the link (and
     * its invitation) was opened.
     */
    @Transactional(noRollbackFor = BusinessException.class)
    public LinkDetails open(String token) {
        Instant now = Instant.now();
        RegistrationLink link = valid(token, Set.of(LinkPurpose.SELF_REGISTRATION, LinkPurpose.INVITATION,
                LinkPurpose.STAFF_INVITATION, LinkPurpose.TEAM_INVITATION, LinkPurpose.PASSWORD_RESET), now);
        link.markOpened(now);
        Invitation invitation = null;
        if (link.getInvitationId() != null) {
            invitation = invitations.findById(link.getInvitationId()).orElse(null);
            if (invitation != null && invitation.getStatus() == InvitationStatus.SENT) {
                invitation.opened();
                audit.recordSystem("INVITATION_OPENED", "invitation", invitation.getId(), null, null, null);
            }
        }
        String displayName = null;
        if (link.getUserId() != null) {
            displayName = users.findById(link.getUserId()).map(user -> user.getDisplayName()).orElse(null);
        }
        return new LinkDetails(link.getPurpose(), link.getAudience(), link.getEmail(), link.getExpiresAt(),
                invitation == null ? null : prefill(invitation), displayName);
    }

    /** A valid link for one of the given purposes, or LINK_INVALID / LINK_EXPIRED / LINK_USED. */
    @Transactional
    public RegistrationLink requireValid(String token, Set<LinkPurpose> purposes) {
        return valid(token, purposes, Instant.now());
    }

    /** The claim a customer or vendor sign-up works from. */
    @Transactional
    public LinkClaim claim(String token, Audience audience) {
        RegistrationLink link = valid(token, Set.of(LinkPurpose.SELF_REGISTRATION, LinkPurpose.INVITATION),
                Instant.now());
        if (link.getAudience() != audience) {
            throw linkInvalid();
        }
        Invitation invitation = link.getInvitationId() == null ? null
                : invitations.findById(link.getInvitationId()).orElseThrow(LinkService::linkInvalid);
        if (invitation != null && invitation.getStatus() == InvitationStatus.CANCELLED) {
            throw linkInvalid();
        }
        return new LinkClaim(link.getId(), link.getAudience(), link.getEmail(),
                invitation == null ? null : invitation.getId(),
                invitation == null ? null : invitation.getInvitedBy(),
                invitation == null ? null : prefill(invitation));
    }

    /**
     * Uses up a link at the end of a successful sign-up or reset. Fails with LINK_USED if another
     * request used it first, so two tabs cannot both register.
     */
    @Transactional
    public void consume(UUID linkId, UUID userId) {
        Instant now = Instant.now();
        if (links.markUsed(linkId, now, userId) != 1) {
            throw new BusinessException("LINK_USED", HttpStatus.GONE, "This link has already been used");
        }
        RegistrationLink link = links.findById(linkId).orElseThrow();
        if (link.getInvitationId() != null) {
            invitations.findById(link.getInvitationId()).ifPresent(invitation -> {
                invitation.registered(userId);
                audit.recordAs(userId, "INVITATION_REGISTERED", "invitation", invitation.getId(), null, null,
                        Map.of("registeredUserId", userId));
            });
        }
        // Other open links for this email are no longer needed.
        if (link.getPurpose() == LinkPurpose.SELF_REGISTRATION || link.getPurpose() == LinkPurpose.INVITATION) {
            links.findOpenByEmailAndPurpose(link.getEmail(), LinkPurpose.SELF_REGISTRATION)
                    .forEach(other -> other.supersede(now));
        }
    }

    private RegistrationLink valid(String token, Set<LinkPurpose> purposes, Instant now) {
        if (token == null || token.isBlank()) {
            throw linkInvalid();
        }
        RegistrationLink link = links.findByTokenHash(SecureTokens.sha256(token.trim()))
                .filter(found -> purposes.contains(found.getPurpose()))
                .orElseThrow(LinkService::linkInvalid);
        if (link.getUsedAt() != null) {
            throw new BusinessException("LINK_USED", HttpStatus.GONE,
                    "This link has already been used. Sign in, or ask for a new link");
        }
        if (link.getSupersededAt() != null) {
            throw new BusinessException("LINK_REPLACED", HttpStatus.GONE,
                    "A newer link was sent. Use the latest email");
        }
        if (!link.getExpiresAt().isAfter(now)) {
            throw new BusinessException("LINK_EXPIRED", HttpStatus.GONE, "This link has expired. Ask for a new one");
        }
        return link;
    }

    private void checkRate(String email, String clientIp) {
        boolean allowed = rateLimiter.tryAcquire("link:email:" + email,
                properties.rateLimit().linkRequestsPerEmailPerHour(), HOUR);
        if (clientIp != null) {
            allowed &= rateLimiter.tryAcquire("link:ip:" + clientIp,
                    properties.rateLimit().linkRequestsPerIpPerHour(), HOUR);
        }
        if (!allowed) {
            throw new BusinessException("TOO_MANY_REQUESTS", HttpStatus.TOO_MANY_REQUESTS,
                    "Too many requests. Try again in an hour");
        }
    }

    private static LinkClaim.Prefill prefill(Invitation invitation) {
        return new LinkClaim.Prefill(invitation.getCompanyName(), invitation.getContactName(), invitation.getMobile(),
                invitation.getGstin());
    }

    private static BusinessException linkInvalid() {
        return new BusinessException("LINK_INVALID", HttpStatus.NOT_FOUND, "This link is not valid");
    }

    /**
     * What the page behind a link shows.
     *
     * @param prefill     invitation details, or null
     * @param displayName the person's name for a staff or team set-up link, or null
     */
    @Schema(requiredProperties = {"purpose", "audience", "email", "expiresAt"})
    public record LinkDetails(LinkPurpose purpose, Audience audience, String email, Instant expiresAt,
            LinkClaim.Prefill prefill, String displayName) {
    }
}

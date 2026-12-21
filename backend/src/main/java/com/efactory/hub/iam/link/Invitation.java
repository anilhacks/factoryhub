package com.efactory.hub.iam.link;

import com.efactory.hub.iam.Audience;
import com.efactory.hub.shared.persistence.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** An invitation from Sales or Vendor Management to register (FR-CO-01a, FR-VO-01a). */
@Entity
@Table(name = "invitation", schema = "iam")
public class Invitation extends AuditedEntity {

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Audience audience;

    @Column(nullable = false)
    private String companyName;

    @Column(nullable = false)
    private String contactName;

    @Column(nullable = false)
    private String email;

    private String mobile;
    private String gstin;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private InvitationStatus status = InvitationStatus.SENT;

    @Column(nullable = false)
    private Instant expiresAt;

    @Column(nullable = false)
    private UUID invitedBy;

    private UUID registeredUserId;

    protected Invitation() {
    }

    public Invitation(Audience audience, String companyName, String contactName, String email, String mobile,
            String gstin, UUID invitedBy, Instant expiresAt) {
        this.audience = audience;
        this.companyName = companyName;
        this.contactName = contactName;
        this.email = email;
        this.mobile = mobile;
        this.gstin = gstin;
        this.invitedBy = invitedBy;
        this.expiresAt = expiresAt;
    }

    /** Status as users see it: an unanswered invitation past its expiry shows as EXPIRED. */
    public InvitationStatus effectiveStatus(Instant now) {
        boolean waiting = status == InvitationStatus.SENT || status == InvitationStatus.OPENED;
        return waiting && !expiresAt.isAfter(now) ? InvitationStatus.EXPIRED : status;
    }

    public boolean isAwaitingRegistration(Instant now) {
        InvitationStatus effective = effectiveStatus(now);
        return effective == InvitationStatus.SENT || effective == InvitationStatus.OPENED;
    }

    public void opened() {
        if (status == InvitationStatus.SENT) {
            status = InvitationStatus.OPENED;
        }
    }

    public void resent(Instant newExpiry) {
        status = InvitationStatus.SENT;
        expiresAt = newExpiry;
    }

    public void cancel() {
        status = InvitationStatus.CANCELLED;
    }

    public void registered(UUID userId) {
        status = InvitationStatus.REGISTERED;
        registeredUserId = userId;
    }

    public Map<String, Object> auditView() {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("audience", audience);
        view.put("companyName", companyName);
        view.put("contactName", contactName);
        view.put("email", email);
        view.put("mobile", mobile);
        view.put("gstin", gstin);
        view.put("status", status);
        view.put("expiresAt", expiresAt);
        return view;
    }

    public Audience getAudience() {
        return audience;
    }

    public String getCompanyName() {
        return companyName;
    }

    public String getContactName() {
        return contactName;
    }

    public String getEmail() {
        return email;
    }

    public String getMobile() {
        return mobile;
    }

    public String getGstin() {
        return gstin;
    }

    public InvitationStatus getStatus() {
        return status;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public UUID getInvitedBy() {
        return invitedBy;
    }

    public UUID getRegisteredUserId() {
        return registeredUserId;
    }
}

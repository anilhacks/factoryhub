package com.efactory.hub.iam.link;

import com.efactory.hub.iam.Audience;
import com.efactory.hub.shared.persistence.AssignedIdEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** A single-use emailed link; only the SHA-256 of its token is stored (NFR-13). */
@Entity
@Table(name = "registration_link", schema = "iam")
public class RegistrationLink extends AssignedIdEntity {

    @Column(nullable = false, unique = true)
    private String tokenHash;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private LinkPurpose purpose;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Audience audience;

    @Column(nullable = false)
    private String email;

    private UUID invitationId;
    private UUID userId;

    @Column(nullable = false)
    private Instant expiresAt;

    private Instant openedAt;
    private Instant usedAt;
    private Instant supersededAt;

    @Column(nullable = false)
    private Instant createdAt;

    protected RegistrationLink() {
    }

    public RegistrationLink(String tokenHash, LinkPurpose purpose, Audience audience, String email,
            UUID invitationId, UUID userId, Instant createdAt, Instant expiresAt) {
        this.tokenHash = tokenHash;
        this.purpose = purpose;
        this.audience = audience;
        this.email = email;
        this.invitationId = invitationId;
        this.userId = userId;
        this.createdAt = createdAt;
        this.expiresAt = expiresAt;
    }

    public boolean isOpen(Instant now) {
        return usedAt == null && supersededAt == null && expiresAt.isAfter(now);
    }

    public void markOpened(Instant now) {
        if (openedAt == null) {
            openedAt = now;
        }
    }

    public void supersede(Instant now) {
        if (usedAt == null && supersededAt == null) {
            supersededAt = now;
        }
    }

    public LinkPurpose getPurpose() {
        return purpose;
    }

    public Audience getAudience() {
        return audience;
    }

    public String getEmail() {
        return email;
    }

    public UUID getInvitationId() {
        return invitationId;
    }

    public UUID getUserId() {
        return userId;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public Instant getUsedAt() {
        return usedAt;
    }

    public Instant getSupersededAt() {
        return supersededAt;
    }
}

package com.efactory.hub.iam.signin;

import com.efactory.hub.shared.persistence.AssignedIdEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/**
 * A refresh token (only its hash). Each use rotates it; presenting a rotated token again means it
 * was stolen, and the whole family is revoked.
 */
@Entity
@Table(name = "refresh_token", schema = "iam")
public class RefreshToken extends AssignedIdEntity {

    @Column(nullable = false)
    private UUID userId;

    @Column(nullable = false)
    private UUID familyId;

    @Column(nullable = false, unique = true)
    private String tokenHash;

    @Column(nullable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private Instant idleExpiresAt;

    @Column(nullable = false)
    private Instant absoluteExpiresAt;

    private Instant rotatedAt;
    private Instant revokedAt;

    protected RefreshToken() {
    }

    public RefreshToken(UUID userId, UUID familyId, String tokenHash, Instant now, Instant idleExpiresAt,
            Instant absoluteExpiresAt) {
        this.userId = userId;
        this.familyId = familyId;
        this.tokenHash = tokenHash;
        this.createdAt = now;
        this.idleExpiresAt = idleExpiresAt;
        this.absoluteExpiresAt = absoluteExpiresAt;
    }

    public boolean isUsable(Instant now) {
        return rotatedAt == null && revokedAt == null && idleExpiresAt.isAfter(now) && absoluteExpiresAt.isAfter(now);
    }

    public boolean wasRotated() {
        return rotatedAt != null;
    }

    public Instant rotatedAtOrNull() {
        return rotatedAt;
    }

    public void rotate(Instant now) {
        rotatedAt = now;
    }

    public void revoke(Instant now) {
        if (revokedAt == null) {
            revokedAt = now;
        }
    }

    public UUID getUserId() {
        return userId;
    }

    public UUID getFamilyId() {
        return familyId;
    }

    public Instant getAbsoluteExpiresAt() {
        return absoluteExpiresAt;
    }
}

package com.efactory.hub.iam.signin;

import com.efactory.hub.shared.persistence.AssignedIdEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** A single-use two-factor recovery code (ST-01.5); only its hash is stored. */
@Entity
@Table(name = "recovery_code", schema = "iam")
public class RecoveryCode extends AssignedIdEntity {

    @Column(nullable = false)
    private UUID userId;

    @Column(nullable = false)
    private String codeHash;

    @Column(nullable = false)
    private Instant createdAt;

    private Instant usedAt;

    protected RecoveryCode() {
    }

    public RecoveryCode(UUID userId, String codeHash, Instant now) {
        this.userId = userId;
        this.codeHash = codeHash;
        this.createdAt = now;
    }

    public String getCodeHash() {
        return codeHash;
    }

    public boolean isUnused() {
        return usedAt == null;
    }

    public void use(Instant now) {
        usedAt = now;
    }
}

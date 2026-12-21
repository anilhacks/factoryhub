package com.efactory.hub.iam.signin;

import com.efactory.hub.iam.OtpChannel;
import com.efactory.hub.iam.SignInStep;
import com.efactory.hub.shared.persistence.AssignedIdEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** The second sign-in step after a correct password or a completed sign-up form. */
@Entity
@Table(name = "sign_in_challenge", schema = "iam")
public class SignInChallenge extends AssignedIdEntity {

    @Column(nullable = false)
    private UUID userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private SignInStep.Step kind;

    @Enumerated(EnumType.STRING)
    private OtpChannel channel;

    private String codeHash;
    private Instant codeExpiresAt;
    private int sends;
    private int failedAttempts;
    private String pendingSecretEnc;

    @Column(nullable = false)
    private Instant expiresAt;

    private Instant completedAt;

    @Column(nullable = false)
    private Instant createdAt;

    protected SignInChallenge() {
    }

    public SignInChallenge(UUID userId, SignInStep.Step kind, Instant now, Instant expiresAt) {
        this.userId = userId;
        this.kind = kind;
        this.createdAt = now;
        this.expiresAt = expiresAt;
    }

    public boolean isActive(Instant now) {
        return completedAt == null && expiresAt.isAfter(now);
    }

    public void newCode(OtpChannel channel, String codeHash, Instant codeExpiresAt) {
        this.channel = channel;
        this.codeHash = codeHash;
        this.codeExpiresAt = codeExpiresAt;
        this.sends++;
    }

    public int recordFailure() {
        return ++failedAttempts;
    }

    public void complete(Instant now) {
        this.completedAt = now;
    }

    public UUID getUserId() {
        return userId;
    }

    public SignInStep.Step getKind() {
        return kind;
    }

    public OtpChannel getChannel() {
        return channel;
    }

    public String getCodeHash() {
        return codeHash;
    }

    public Instant getCodeExpiresAt() {
        return codeExpiresAt;
    }

    public int getSends() {
        return sends;
    }

    public String getPendingSecretEnc() {
        return pendingSecretEnc;
    }

    public void setPendingSecretEnc(String pendingSecretEnc) {
        this.pendingSecretEnc = pendingSecretEnc;
    }
}

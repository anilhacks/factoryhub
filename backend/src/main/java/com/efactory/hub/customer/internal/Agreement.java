package com.efactory.hub.customer.internal;

import com.efactory.hub.shared.persistence.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * One revision of a customer's NDA or MSA (ST-08.1, ST-08.2, D-31): generated from a template, signed by
 * the customer (an uploaded scan until O-12), then verified by Sales with validity dates, or rejected.
 * A renewal is a new revision; the one it replaces becomes Superseded once the new one is verified.
 */
@Entity
@Table(name = "agreement", schema = "customer")
class Agreement extends AuditedEntity {

    enum Kind {
        NDA("Mutual NDA", "CUSTOMER_NDA"),
        MSA("Master services agreement", "CUSTOMER_MSA");

        private final String title;
        private final String templateCode;

        Kind(String title, String templateCode) {
            this.title = title;
            this.templateCode = templateCode;
        }

        String title() {
            return title;
        }

        String templateCode() {
            return templateCode;
        }
    }

    enum Status {
        /** Generated; waiting for the customer's signed copy. */
        SENT,
        /** Signed copy uploaded; waiting for Sales to check it. */
        SIGNED,
        VERIFIED,
        /** Signed copy not accepted; the customer uploads another. */
        REJECTED,
        /** Replaced by a verified renewal. */
        SUPERSEDED,
        EXPIRED
    }

    @Column(nullable = false, updatable = false)
    private UUID customerId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private Kind kind;

    @Column(nullable = false, updatable = false)
    private int revision;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status;

    @Column(nullable = false, updatable = false)
    private String templateCode;

    @Column(nullable = false, updatable = false)
    private int templateVersion;

    @Column(nullable = false, updatable = false)
    private UUID generatedFileId;

    private UUID signedFileId;
    private Instant signedUploadedAt;
    private UUID signedUploadedBy;
    private Instant decidedAt;
    private UUID decidedBy;
    private String rejectionReason;
    private LocalDate validFrom;
    private LocalDate validUntil;
    private Instant renewalRemindedAt;

    protected Agreement() {
    }

    Agreement(UUID customerId, Kind kind, int revision, String templateCode, int templateVersion,
            UUID generatedFileId) {
        this.customerId = customerId;
        this.kind = kind;
        this.revision = revision;
        this.templateCode = templateCode;
        this.templateVersion = templateVersion;
        this.generatedFileId = generatedFileId;
        this.status = Status.SENT;
    }

    boolean awaitingSignedCopy() {
        return status == Status.SENT || status == Status.REJECTED;
    }

    void signedCopyUploaded(UUID fileId, UUID by, Instant now) {
        this.signedFileId = fileId;
        this.signedUploadedBy = by;
        this.signedUploadedAt = now;
        this.status = Status.SIGNED;
        this.rejectionReason = null;
        this.decidedAt = null;
        this.decidedBy = null;
    }

    void verified(LocalDate from, LocalDate until, UUID by, Instant now) {
        this.status = Status.VERIFIED;
        this.validFrom = from;
        this.validUntil = until;
        this.decidedBy = by;
        this.decidedAt = now;
        this.rejectionReason = null;
    }

    void rejected(String reason, UUID by, Instant now) {
        this.status = Status.REJECTED;
        this.rejectionReason = reason;
        this.decidedBy = by;
        this.decidedAt = now;
    }

    void superseded() {
        this.status = Status.SUPERSEDED;
    }

    void expired() {
        this.status = Status.EXPIRED;
    }

    void renewalReminded(Instant now) {
        this.renewalRemindedAt = now;
    }

    /** Verified and in force on {@code today}. */
    boolean inForce(LocalDate today) {
        return status == Status.VERIFIED && validFrom != null && !today.isBefore(validFrom)
                && validUntil != null && today.isBefore(validUntil);
    }

    Map<String, Object> auditView() {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("kind", kind);
        view.put("revision", revision);
        view.put("status", status);
        view.put("templateCode", templateCode);
        view.put("templateVersion", templateVersion);
        view.put("generatedFileId", generatedFileId);
        view.put("signedFileId", signedFileId);
        view.put("rejectionReason", rejectionReason);
        view.put("validFrom", validFrom);
        view.put("validUntil", validUntil);
        return view;
    }

    UUID getCustomerId() {
        return customerId;
    }

    Kind getKind() {
        return kind;
    }

    int getRevision() {
        return revision;
    }

    Status getStatus() {
        return status;
    }

    String getTemplateCode() {
        return templateCode;
    }

    int getTemplateVersion() {
        return templateVersion;
    }

    UUID getGeneratedFileId() {
        return generatedFileId;
    }

    UUID getSignedFileId() {
        return signedFileId;
    }

    Instant getSignedUploadedAt() {
        return signedUploadedAt;
    }

    Instant getDecidedAt() {
        return decidedAt;
    }

    String getRejectionReason() {
        return rejectionReason;
    }

    LocalDate getValidFrom() {
        return validFrom;
    }

    LocalDate getValidUntil() {
        return validUntil;
    }

    Instant getRenewalRemindedAt() {
        return renewalRemindedAt;
    }
}

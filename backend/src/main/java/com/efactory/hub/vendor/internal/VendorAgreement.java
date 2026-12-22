package com.efactory.hub.vendor.internal;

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
 * One revision of a vendor's NDA, SLA, QAP or confidentiality policy (FR-VO-14, D-36): generated from a
 * template, signed by the vendor (an uploaded scan until O-12), then verified with validity dates or
 * rejected. A renewal is a new revision; the one it replaces is superseded once the renewal is verified.
 */
@Entity
@Table(name = "agreement", schema = "vendor")
class VendorAgreement extends AuditedEntity {

    enum Kind {
        NDA("Mutual NDA", "VENDOR_NDA"),
        SLA("Service level agreement", "VENDOR_SLA"),
        QAP("Quality assurance plan", "VENDOR_QAP"),
        CONFIDENTIALITY("Confidentiality policy", "VENDOR_CONFIDENTIALITY");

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
        SENT, SIGNED, VERIFIED, REJECTED, SUPERSEDED, EXPIRED
    }

    @Column(nullable = false, updatable = false)
    private UUID vendorId;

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
    private Instant lastRemindedAt;
    private Instant renewalRemindedAt;

    protected VendorAgreement() {
    }

    VendorAgreement(UUID vendorId, Kind kind, int revision, String templateCode, int templateVersion,
            UUID generatedFileId) {
        this.vendorId = vendorId;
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

    void reminded(Instant now) {
        this.lastRemindedAt = now;
    }

    void renewalReminded(Instant now) {
        this.renewalRemindedAt = now;
    }

    /** Verified and in force on {@code today} (the end date is exclusive). */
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

    UUID getVendorId() {
        return vendorId;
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

    String getRejectionReason() {
        return rejectionReason;
    }

    LocalDate getValidFrom() {
        return validFrom;
    }

    LocalDate getValidUntil() {
        return validUntil;
    }

    Instant getLastRemindedAt() {
        return lastRemindedAt;
    }
}

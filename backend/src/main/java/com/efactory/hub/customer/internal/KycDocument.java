package com.efactory.hub.customer.internal;

import com.efactory.hub.documents.FileInfo;
import com.efactory.hub.shared.persistence.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** The current document a customer uploaded for one checklist item, with the reviewer's decision. */
@Entity
@Table(name = "kyc_document", schema = "customer")
public class KycDocument extends AuditedEntity {

    public static final String UPLOADED = "UPLOADED";
    public static final String APPROVED = "APPROVED";
    public static final String REJECTED = "REJECTED";

    @Column(nullable = false, updatable = false)
    private UUID customerId;

    @Column(nullable = false, updatable = false)
    private String requirementCode;

    @Column(nullable = false)
    private UUID fileId;

    @Column(nullable = false)
    private String fileName;

    @Column(nullable = false)
    private String contentType;

    @Column(nullable = false)
    private long sizeBytes;

    @Column(nullable = false)
    private String status;

    private String reason;

    @Column(nullable = false)
    private UUID uploadedBy;

    @Column(nullable = false)
    private Instant uploadedAt;

    private UUID reviewedBy;
    private Instant reviewedAt;

    protected KycDocument() {
    }

    public KycDocument(UUID customerId, String requirementCode) {
        this.customerId = customerId;
        this.requirementCode = requirementCode;
    }

    /** A new file replaces the old one and needs a fresh decision. */
    public void replaceFile(FileInfo file, UUID by, Instant now) {
        this.fileId = file.id();
        this.fileName = file.fileName();
        this.contentType = file.contentType();
        this.sizeBytes = file.sizeBytes();
        this.uploadedBy = by;
        this.uploadedAt = now;
        this.status = UPLOADED;
        this.reason = null;
        this.reviewedBy = null;
        this.reviewedAt = null;
    }

    public void decide(boolean approve, String reason, UUID by, Instant now) {
        this.status = approve ? APPROVED : REJECTED;
        this.reason = approve ? null : reason;
        this.reviewedBy = by;
        this.reviewedAt = now;
    }

    public Map<String, Object> auditView() {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("requirementCode", requirementCode);
        view.put("fileId", fileId);
        view.put("fileName", fileName);
        view.put("status", status);
        view.put("reason", reason);
        return view;
    }

    public UUID getCustomerId() {
        return customerId;
    }

    public String getRequirementCode() {
        return requirementCode;
    }

    public UUID getFileId() {
        return fileId;
    }

    public String getFileName() {
        return fileName;
    }

    public String getContentType() {
        return contentType;
    }

    public long getSizeBytes() {
        return sizeBytes;
    }

    public String getStatus() {
        return status;
    }

    public String getReason() {
        return reason;
    }

    public Instant getUploadedAt() {
        return uploadedAt;
    }

    public Instant getReviewedAt() {
        return reviewedAt;
    }
}

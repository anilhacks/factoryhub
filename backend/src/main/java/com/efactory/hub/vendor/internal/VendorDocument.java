package com.efactory.hub.vendor.internal;

import com.efactory.hub.documents.FileInfo;
import com.efactory.hub.shared.persistence.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** The current file a vendor uploaded for one required document. */
@Entity
@Table(name = "vendor_document", schema = "vendor")
public class VendorDocument extends AuditedEntity {

    @Column(nullable = false, updatable = false)
    private UUID vendorId;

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
    private UUID uploadedBy;

    @Column(nullable = false)
    private Instant uploadedAt;

    protected VendorDocument() {
    }

    public VendorDocument(UUID vendorId, String requirementCode) {
        this.vendorId = vendorId;
        this.requirementCode = requirementCode;
    }

    public void replaceFile(FileInfo file, UUID by, Instant now) {
        this.fileId = file.id();
        this.fileName = file.fileName();
        this.contentType = file.contentType();
        this.sizeBytes = file.sizeBytes();
        this.uploadedBy = by;
        this.uploadedAt = now;
    }

    public Map<String, Object> auditView() {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("requirementCode", requirementCode);
        view.put("fileId", fileId);
        view.put("fileName", fileName);
        return view;
    }

    public UUID getVendorId() {
        return vendorId;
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

    public Instant getUploadedAt() {
        return uploadedAt;
    }
}

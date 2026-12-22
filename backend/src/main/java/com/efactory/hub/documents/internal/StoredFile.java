package com.efactory.hub.documents.internal;

import com.efactory.hub.documents.FileInfo;
import com.efactory.hub.documents.FilePurpose;
import com.efactory.hub.shared.persistence.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** One uploaded file (docs.file). The bytes are in object storage under {@code bucket/objectKey}. */
@Entity
@Table(name = "file", schema = "docs")
class StoredFile extends AuditedEntity {

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private FilePurpose purpose;

    @Column(updatable = false)
    private UUID tenantId;

    @Column(nullable = false, updatable = false)
    private String bucket;

    @Column(nullable = false, updatable = false)
    private String objectKey;

    @Column(nullable = false, updatable = false)
    private String fileName;

    @Column(nullable = false, updatable = false)
    private String contentType;

    @Column(name = "size_bytes", nullable = false, updatable = false)
    private long sizeBytes;

    @Column(nullable = false, updatable = false)
    private long partSize;

    @Column(nullable = false, updatable = false)
    private int partCount;

    private String uploadId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private FileStatus status;

    @Column(nullable = false)
    private Instant uploadExpiresAt;

    private Instant completedAt;
    private String rejectedReason;

    @Column(nullable = false, updatable = false)
    private UUID uploadedBy;

    protected StoredFile() {
    }

    StoredFile(FilePurpose purpose, UUID tenantId, String bucket, String fileName, String contentType,
            long sizeBytes, long partSize, UUID uploadedBy, Instant uploadExpiresAt) {
        this.purpose = purpose;
        this.tenantId = tenantId;
        this.bucket = bucket;
        this.objectKey = purpose.name().toLowerCase(java.util.Locale.ROOT) + "/"
                + (tenantId == null ? "platform" : tenantId) + "/" + getId();
        this.fileName = fileName;
        this.contentType = contentType;
        this.sizeBytes = sizeBytes;
        this.partSize = partSize;
        this.partCount = (int) ((sizeBytes + partSize - 1) / partSize);
        this.uploadedBy = uploadedBy;
        this.status = FileStatus.UPLOADING;
        this.uploadExpiresAt = uploadExpiresAt;
    }

    /** A file the server generated and stored in one piece; available at once. */
    static StoredFile generated(FilePurpose purpose, UUID tenantId, String bucket, String fileName,
            String contentType, long sizeBytes, UUID createdBy, Instant now) {
        StoredFile file = new StoredFile(purpose, tenantId, bucket, fileName, contentType, sizeBytes, sizeBytes,
                createdBy, now);
        file.completed(now);
        return file;
    }

    /** Size of a part: every part is full size except possibly the last. */
    long expectedPartSize(int partNumber) {
        return partNumber < partCount ? partSize : sizeBytes - partSize * (partCount - 1);
    }

    void started(String uploadId) {
        this.uploadId = uploadId;
    }

    void completed(Instant now) {
        this.status = FileStatus.AVAILABLE;
        this.completedAt = now;
        this.uploadId = null;
    }

    void rejected(String reason) {
        this.status = FileStatus.REJECTED;
        this.rejectedReason = reason;
        this.uploadId = null;
    }

    void aborted() {
        this.status = FileStatus.ABORTED;
        this.uploadId = null;
    }

    FileInfo info() {
        return new FileInfo(getId(), purpose, tenantId, fileName, contentType, sizeBytes, completedAt);
    }

    FilePurpose getPurpose() {
        return purpose;
    }

    UUID getTenantId() {
        return tenantId;
    }

    String getBucket() {
        return bucket;
    }

    String getObjectKey() {
        return objectKey;
    }

    String getFileName() {
        return fileName;
    }

    String getContentType() {
        return contentType;
    }

    long getSizeBytes() {
        return sizeBytes;
    }

    long getPartSize() {
        return partSize;
    }

    int getPartCount() {
        return partCount;
    }

    String getUploadId() {
        return uploadId;
    }

    FileStatus getStatus() {
        return status;
    }

    Instant getUploadExpiresAt() {
        return uploadExpiresAt;
    }

    UUID getUploadedBy() {
        return uploadedBy;
    }
}

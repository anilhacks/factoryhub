package com.efactory.hub.quality.internal;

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

/**
 * A QC document of an order (ST-22.6, D-66): a vendor's, on its PO, or factoryHub's own. The client sees it only once
 * Quality verified it, through {@code clientFileId} when Quality replaced a copy that showed the vendor.
 */
@Entity
@Table(name = "qc_document", schema = "quality")
class QcDocument extends AuditedEntity {

    enum Kind { INSPECTION_REPORT, MATERIAL_TEST_CERTIFICATE, FAI, OTHER }

    enum Source { VENDOR, FACTORY_HUB }

    enum Status { SUBMITTED, VERIFIED, REJECTED }

    @Column(nullable = false, updatable = false)
    private UUID orderId;
    @Column(updatable = false)
    private UUID vendorPoId;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Kind kind;
    @Column(nullable = false)
    private String title;
    @Column(nullable = false, updatable = false)
    private UUID fileId;
    private UUID clientFileId;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private Source source;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status = Status.SUBMITTED;
    private String reviewNote;
    private Instant reviewedAt;
    private UUID reviewedBy;

    protected QcDocument() {
    }

    QcDocument(UUID orderId, UUID vendorPoId, Kind kind, String title, UUID fileId, Source source) {
        this.orderId = orderId;
        this.vendorPoId = vendorPoId;
        this.kind = kind;
        this.title = title;
        this.fileId = fileId;
        this.source = source;
    }

    void verify(UUID clientFileId, UUID by) {
        this.clientFileId = clientFileId;
        this.status = Status.VERIFIED;
        this.reviewNote = null;
        this.reviewedAt = Instant.now();
        this.reviewedBy = by;
    }

    void reject(String reason, UUID by) {
        this.status = Status.REJECTED;
        this.reviewNote = reason;
        this.reviewedAt = Instant.now();
        this.reviewedBy = by;
    }

    /** The file the client downloads: Quality's cleaned copy if there is one. */
    UUID clientFile() {
        return clientFileId != null ? clientFileId : fileId;
    }

    Map<String, Object> auditView() {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("kind", kind);
        view.put("title", title);
        view.put("fileId", fileId);
        view.put("clientFileId", clientFileId);
        view.put("status", status);
        view.put("reviewNote", reviewNote);
        return view;
    }

    UUID getOrderId() { return orderId; }
    UUID getVendorPoId() { return vendorPoId; }
    Kind getKind() { return kind; }
    String getTitle() { return title; }
    UUID getFileId() { return fileId; }
    UUID getClientFileId() { return clientFileId; }
    Source getSource() { return source; }
    Status getStatus() { return status; }
    String getReviewNote() { return reviewNote; }
    Instant getReviewedAt() { return reviewedAt; }
}

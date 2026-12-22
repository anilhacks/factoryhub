package com.efactory.hub.fieldaudit.internal;

import com.efactory.hub.shared.persistence.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** A time-stamped site photo with where it was taken (FR-VO-05). */
@Entity
@Table(name = "evidence_photo", schema = "field_audit")
class EvidencePhoto extends AuditedEntity {

    @Column(nullable = false, updatable = false)
    private UUID auditId;

    @Column(nullable = false, updatable = false)
    private UUID fileId;

    private String caption;
    private BigDecimal latitude;
    private BigDecimal longitude;

    @Column(nullable = false)
    private Instant takenAt;

    protected EvidencePhoto() {
    }

    EvidencePhoto(UUID auditId, UUID fileId, String caption, BigDecimal latitude, BigDecimal longitude,
            Instant takenAt) {
        this.auditId = auditId;
        this.fileId = fileId;
        this.caption = caption;
        this.latitude = latitude;
        this.longitude = longitude;
        this.takenAt = takenAt;
    }

    Map<String, Object> auditView() {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("fileId", fileId);
        view.put("caption", caption);
        view.put("latitude", latitude);
        view.put("longitude", longitude);
        view.put("takenAt", takenAt);
        return view;
    }

    UUID getAuditId() {
        return auditId;
    }

    UUID getFileId() {
        return fileId;
    }

    String getCaption() {
        return caption;
    }

    BigDecimal getLatitude() {
        return latitude;
    }

    BigDecimal getLongitude() {
        return longitude;
    }

    Instant getTakenAt() {
        return takenAt;
    }
}

package com.efactory.hub.fieldaudit.internal;

import com.efactory.hub.shared.persistence.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * The sample job a vendor machined during the technical audit, measured against tolerances
 * ({@code field_audit.measurement}), or the FAI report accepted instead (FR-VO-11).
 */
@Entity
@Table(name = "sample_job", schema = "field_audit")
class SampleJob extends AuditedEntity {

    enum Mode { SAMPLE_JOB, FAI }

    @Column(nullable = false, updatable = false)
    private UUID auditId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Mode mode;

    @Column(nullable = false)
    private String description;

    private UUID drawingFileId;
    private UUID faiFileId;

    protected SampleJob() {
    }

    SampleJob(UUID auditId) {
        this.auditId = auditId;
    }

    void update(Mode mode, String description, UUID drawingFileId, UUID faiFileId) {
        this.mode = mode;
        this.description = description;
        this.drawingFileId = drawingFileId;
        this.faiFileId = faiFileId;
    }

    Map<String, Object> auditView() {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("mode", mode);
        view.put("description", description);
        view.put("drawingFileId", drawingFileId);
        view.put("faiFileId", faiFileId);
        return view;
    }

    UUID getAuditId() {
        return auditId;
    }

    Mode getMode() {
        return mode;
    }

    String getDescription() {
        return description;
    }

    UUID getDrawingFileId() {
        return drawingFileId;
    }

    UUID getFaiFileId() {
        return faiFileId;
    }
}

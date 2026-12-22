package com.efactory.hub.fieldaudit.internal;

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

/** A certificate seen on the technical audit, with its expiry (FR-VO-10). */
@Entity
@Table(name = "certificate", schema = "field_audit")
class Certificate extends AuditedEntity {

    enum Kind { ISO_9001, ASME, AWS, CALIBRATION, OTHER }

    @Column(nullable = false, updatable = false)
    private UUID auditId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private Kind kind;

    @Column(nullable = false, updatable = false)
    private String name;

    @Column(nullable = false, updatable = false)
    private UUID fileId;

    @Column(updatable = false)
    private LocalDate expiresOn;

    private Instant dueRemindedAt;

    protected Certificate() {
    }

    Certificate(UUID auditId, Kind kind, String name, UUID fileId, LocalDate expiresOn) {
        this.auditId = auditId;
        this.kind = kind;
        this.name = name;
        this.fileId = fileId;
        this.expiresOn = expiresOn;
    }

    void reminded(Instant at) {
        this.dueRemindedAt = at;
    }

    Map<String, Object> auditView() {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("kind", kind);
        view.put("name", name);
        view.put("fileId", fileId);
        view.put("expiresOn", expiresOn);
        return view;
    }

    UUID getAuditId() {
        return auditId;
    }

    Kind getKind() {
        return kind;
    }

    String getName() {
        return name;
    }

    UUID getFileId() {
        return fileId;
    }

    LocalDate getExpiresOn() {
        return expiresOn;
    }
}

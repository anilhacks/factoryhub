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

/** Corrective action requested after a technical audit, with its re-audit due date (FR-VO-12, D-36). */
@Entity
@Table(name = "capa", schema = "field_audit")
class Capa extends AuditedEntity {

    enum Status { OPEN, CLOSED }

    @Column(nullable = false, updatable = false)
    private UUID auditId;

    @Column(nullable = false, updatable = false)
    private UUID vendorId;

    @Column(nullable = false, updatable = false)
    private String findings;

    @Column(nullable = false)
    private LocalDate dueOn;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status;

    private Instant remindedAt;
    private Instant closedAt;
    private UUID closedBy;

    protected Capa() {
    }

    Capa(UUID auditId, UUID vendorId, String findings, LocalDate dueOn) {
        this.auditId = auditId;
        this.vendorId = vendorId;
        this.findings = findings;
        this.dueOn = dueOn;
        this.status = Status.OPEN;
    }

    void close(UUID by, Instant at) {
        this.status = Status.CLOSED;
        this.closedBy = by;
        this.closedAt = at;
    }

    void reminded(Instant at) {
        this.remindedAt = at;
    }

    Map<String, Object> auditView() {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("findings", findings);
        view.put("dueOn", dueOn);
        view.put("status", status);
        view.put("closedAt", closedAt);
        return view;
    }

    UUID getAuditId() {
        return auditId;
    }

    UUID getVendorId() {
        return vendorId;
    }

    String getFindings() {
        return findings;
    }

    LocalDate getDueOn() {
        return dueOn;
    }

    Status getStatus() {
        return status;
    }

    Instant getRemindedAt() {
        return remindedAt;
    }
}

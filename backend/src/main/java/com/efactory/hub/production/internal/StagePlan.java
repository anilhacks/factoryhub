package com.efactory.hub.production.internal;

import com.efactory.hub.shared.persistence.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** The planned date of one stage on a vendor PO, and when the vendor reached it (ST-21.1, ST-21.3). */
@Entity
@Table(name = "stage_plan", schema = "prod")
class StagePlan extends AuditedEntity {

    @Column(nullable = false, updatable = false)
    private UUID vendorPoId;
    @Column(nullable = false, updatable = false)
    private UUID orderId;
    @Column(nullable = false, updatable = false)
    private String stageCode;
    private LocalDate plannedDate;
    private Instant actualAt;

    protected StagePlan() {
    }

    StagePlan(UUID vendorPoId, UUID orderId, String stageCode, LocalDate plannedDate) {
        this.vendorPoId = vendorPoId;
        this.orderId = orderId;
        this.stageCode = stageCode;
        this.plannedDate = plannedDate;
    }

    void plan(LocalDate date) {
        this.plannedDate = date;
    }

    void reached(Instant at) {
        this.actualAt = at;
    }

    Map<String, Object> auditView() {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("stage", stageCode);
        view.put("plannedDate", plannedDate);
        view.put("actualAt", actualAt);
        return view;
    }

    UUID getVendorPoId() { return vendorPoId; }
    UUID getOrderId() { return orderId; }
    String getStageCode() { return stageCode; }
    LocalDate getPlannedDate() { return plannedDate; }
    Instant getActualAt() { return actualAt; }
}

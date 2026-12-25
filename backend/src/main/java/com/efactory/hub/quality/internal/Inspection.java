package com.efactory.hub.quality.internal;

import com.efactory.hub.quality.HoldPoint;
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

/** One inspection of a hold point on a vendor PO (ST-22.3, ST-22.4); attempt 2, 3 … after rework (D-65). */
@Entity
@Table(name = "inspection", schema = "quality")
class Inspection extends AuditedEntity {

    enum Status { REQUESTED, SCHEDULED, PASSED, FAILED }

    @Column(nullable = false, updatable = false)
    private UUID orderId;
    @Column(nullable = false, updatable = false)
    private UUID vendorPoId;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private HoldPoint holdPoint;
    @Column(nullable = false, updatable = false)
    private int attempt;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status = Status.REQUESTED;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Location location;
    private String locationReason;
    private String tpiaName;
    private LocalDate scheduledOn;
    private UUID inspectorId;
    private String resultNote;
    private Instant inspectedAt;
    private UUID inspectedBy;

    protected Inspection() {
    }

    Inspection(UUID orderId, UUID vendorPoId, HoldPoint holdPoint, int attempt, Location location,
            String locationReason, String tpiaName) {
        this.orderId = orderId;
        this.vendorPoId = vendorPoId;
        this.holdPoint = holdPoint;
        this.attempt = attempt;
        this.location = location;
        this.locationReason = locationReason;
        this.tpiaName = tpiaName;
    }

    void schedule(Location location, String locationReason, String tpiaName, LocalDate on, UUID inspectorId) {
        this.location = location;
        this.locationReason = locationReason;
        this.tpiaName = tpiaName;
        this.scheduledOn = on;
        this.inspectorId = inspectorId;
        this.status = Status.SCHEDULED;
    }

    void result(boolean passed, String note, UUID by) {
        this.status = passed ? Status.PASSED : Status.FAILED;
        this.resultNote = note;
        this.inspectedAt = Instant.now();
        this.inspectedBy = by;
    }

    boolean isOpen() {
        return status == Status.REQUESTED || status == Status.SCHEDULED;
    }

    Map<String, Object> auditView() {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("holdPoint", holdPoint);
        view.put("attempt", attempt);
        view.put("status", status);
        view.put("location", location);
        view.put("locationReason", locationReason);
        view.put("tpiaName", tpiaName);
        view.put("scheduledOn", scheduledOn);
        view.put("inspectorId", inspectorId);
        view.put("resultNote", resultNote);
        return view;
    }

    UUID getOrderId() { return orderId; }
    UUID getVendorPoId() { return vendorPoId; }
    HoldPoint getHoldPoint() { return holdPoint; }
    int getAttempt() { return attempt; }
    Status getStatus() { return status; }
    Location getLocation() { return location; }
    String getLocationReason() { return locationReason; }
    String getTpiaName() { return tpiaName; }
    LocalDate getScheduledOn() { return scheduledOn; }
    UUID getInspectorId() { return inspectorId; }
    String getResultNote() { return resultNote; }
    Instant getInspectedAt() { return inspectedAt; }
    UUID getInspectedBy() { return inspectedBy; }
}

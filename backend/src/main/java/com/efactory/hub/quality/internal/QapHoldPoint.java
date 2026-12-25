package com.efactory.hub.quality.internal;

import com.efactory.hub.quality.HoldPoint;
import com.efactory.hub.shared.persistence.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import java.util.UUID;

/** A hold point of a QAP with its criteria and where it is inspected (FR-PS-14, FR-CF-04). */
@Entity
@Table(name = "hold_point", schema = "quality")
class QapHoldPoint extends AuditedEntity {

    @Column(nullable = false, updatable = false)
    private UUID qapId;
    @Column(nullable = false, updatable = false)
    private UUID orderId;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private HoldPoint kind;
    @Column(nullable = false)
    private String criteria;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Location location;
    private String locationReason;
    private String tpiaName;

    protected QapHoldPoint() {
    }

    QapHoldPoint(UUID qapId, UUID orderId, HoldPoint kind, String criteria, Location location,
            String locationReason, String tpiaName) {
        this.qapId = qapId;
        this.orderId = orderId;
        this.kind = kind;
        this.criteria = criteria;
        this.location = location;
        this.locationReason = locationReason;
        this.tpiaName = tpiaName;
    }

    UUID getQapId() { return qapId; }
    HoldPoint getKind() { return kind; }
    String getCriteria() { return criteria; }
    Location getLocation() { return location; }
    String getLocationReason() { return locationReason; }
    String getTpiaName() { return tpiaName; }
}

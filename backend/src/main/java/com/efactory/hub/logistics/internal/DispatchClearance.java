package com.efactory.hub.logistics.internal;

import com.efactory.hub.shared.persistence.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** The client's dispatch clearance of an order (ST-24.1): who and when. */
@Entity
@Table(name = "dispatch_clearance", schema = "logistics")
class DispatchClearance extends AuditedEntity {

    @Column(nullable = false, updatable = false)
    private UUID orderId;

    @Column(nullable = false, updatable = false)
    private UUID customerId;

    @Column(updatable = false)
    private String note;

    @Column(nullable = false, updatable = false)
    private Instant clearedAt;

    @Column(nullable = false, updatable = false)
    private UUID clearedBy;

    protected DispatchClearance() {
    }

    DispatchClearance(UUID orderId, UUID customerId, String note, Instant clearedAt, UUID clearedBy) {
        this.orderId = orderId;
        this.customerId = customerId;
        this.note = note;
        this.clearedAt = clearedAt;
        this.clearedBy = clearedBy;
    }

    UUID getOrderId() { return orderId; }
    String getNote() { return note; }
    Instant getClearedAt() { return clearedAt; }
    UUID getClearedBy() { return clearedBy; }
}

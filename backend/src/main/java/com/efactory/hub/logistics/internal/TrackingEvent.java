package com.efactory.hub.logistics.internal;

import com.efactory.hub.shared.persistence.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** One step of a shipment, with the ETA at that time (ST-24.5). The note is for staff only. */
@Entity
@Table(name = "tracking_event", schema = "logistics")
class TrackingEvent extends AuditedEntity {

    @Column(nullable = false, updatable = false)
    private UUID shipmentId;

    @Column(nullable = false, updatable = false)
    private UUID customerId;

    @Column(nullable = false, updatable = false)
    private String status;

    @Column(nullable = false, updatable = false)
    private LocalDate eta;

    @Column(updatable = false)
    private String note;

    @Column(nullable = false, updatable = false)
    private Instant occurredAt;

    protected TrackingEvent() {
    }

    TrackingEvent(UUID shipmentId, UUID customerId, String status, LocalDate eta, String note, Instant occurredAt) {
        this.shipmentId = shipmentId;
        this.customerId = customerId;
        this.status = status;
        this.eta = eta;
        this.note = note;
        this.occurredAt = occurredAt;
    }

    String getStatus() { return status; }
    LocalDate getEta() { return eta; }
    String getNote() { return note; }
    Instant getOccurredAt() { return occurredAt; }
}

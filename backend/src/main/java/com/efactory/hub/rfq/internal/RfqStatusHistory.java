package com.efactory.hub.rfq.internal;

import com.efactory.hub.shared.persistence.AssignedIdEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** One status change of an RFQ, for its timeline. */
@Entity
@Table(name = "rfq_status_history", schema = "rfq")
class RfqStatusHistory extends AssignedIdEntity {

    @Column(nullable = false, updatable = false)
    private UUID rfqId;

    @Enumerated(EnumType.STRING)
    private RfqStatus fromStatus;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private RfqStatus toStatus;

    private String reason;

    @Column(nullable = false)
    private Instant changedAt;

    private UUID changedBy;

    protected RfqStatusHistory() {
    }

    RfqStatusHistory(UUID rfqId, RfqStatus fromStatus, RfqStatus toStatus, String reason, Instant changedAt,
            UUID changedBy) {
        this.rfqId = rfqId;
        this.fromStatus = fromStatus;
        this.toStatus = toStatus;
        this.reason = reason;
        this.changedAt = changedAt;
        this.changedBy = changedBy;
    }

    RfqStatus getFromStatus() {
        return fromStatus;
    }

    RfqStatus getToStatus() {
        return toStatus;
    }

    String getReason() {
        return reason;
    }

    Instant getChangedAt() {
        return changedAt;
    }

    UUID getChangedBy() {
        return changedBy;
    }
}

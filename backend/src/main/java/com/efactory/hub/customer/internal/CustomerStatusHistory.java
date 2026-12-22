package com.efactory.hub.customer.internal;

import com.efactory.hub.shared.persistence.AssignedIdEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** One status change of a customer, kept for the onboarding timeline and reports. */
@Entity
@Table(name = "customer_status_history", schema = "customer")
public class CustomerStatusHistory extends AssignedIdEntity {

    @Column(nullable = false)
    private UUID customerId;

    @Enumerated(EnumType.STRING)
    private CustomerStatus fromStatus;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private CustomerStatus toStatus;

    private String reason;

    @Column(nullable = false)
    private Instant changedAt;

    private UUID changedBy;

    protected CustomerStatusHistory() {
    }

    public CustomerStatusHistory(UUID customerId, CustomerStatus fromStatus, CustomerStatus toStatus, String reason,
            Instant changedAt, UUID changedBy) {
        this.customerId = customerId;
        this.fromStatus = fromStatus;
        this.toStatus = toStatus;
        this.reason = reason;
        this.changedAt = changedAt;
        this.changedBy = changedBy;
    }

    public CustomerStatus getFromStatus() {
        return fromStatus;
    }

    public CustomerStatus getToStatus() {
        return toStatus;
    }

    public String getReason() {
        return reason;
    }

    public Instant getChangedAt() {
        return changedAt;
    }

    public UUID getChangedBy() {
        return changedBy;
    }
}

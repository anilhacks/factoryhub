package com.efactory.hub.finance.internal;

import com.efactory.hub.shared.persistence.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Per order: Finance's release for dispatch before full payment (interim for O-05, D-68) and the last payment
 * request sent to the client.
 */
@Entity
@Table(name = "order_payment", schema = "finance")
class OrderPayment extends AuditedEntity {

    @Column(nullable = false, updatable = false)
    private UUID orderId;

    @Column(nullable = false, updatable = false)
    private UUID customerId;

    private Instant releasedAt;
    private UUID releasedBy;
    private String releaseReason;
    private Instant lastRequestedAt;

    protected OrderPayment() {
    }

    OrderPayment(UUID orderId, UUID customerId) {
        this.orderId = orderId;
        this.customerId = customerId;
    }

    void release(String reason, UUID by, Instant at) {
        this.releaseReason = reason;
        this.releasedBy = by;
        this.releasedAt = at;
    }

    void requested(Instant at) {
        this.lastRequestedAt = at;
    }

    boolean isReleased() {
        return releasedAt != null;
    }

    Map<String, Object> auditView() {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("orderId", orderId);
        view.put("releasedAt", releasedAt);
        view.put("releasedBy", releasedBy);
        view.put("releaseReason", releaseReason);
        return view;
    }

    UUID getOrderId() { return orderId; }
    Instant getReleasedAt() { return releasedAt; }
    UUID getReleasedBy() { return releasedBy; }
    String getReleaseReason() { return releaseReason; }
    Instant getLastRequestedAt() { return lastRequestedAt; }
}

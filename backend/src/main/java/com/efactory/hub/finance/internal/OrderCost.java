package com.efactory.hub.finance.internal;

import com.efactory.hub.shared.persistence.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** A cost of an order besides its vendor POs (ST-23.4), for the margin. Removed, never deleted. Staff only. */
@Entity
@Table(name = "order_cost", schema = "finance")
class OrderCost extends AuditedEntity {

    enum Kind { LOGISTICS, INSPECTION, MATERIAL, OTHER }

    @Column(nullable = false, updatable = false)
    private UUID orderId;

    @Column(nullable = false, updatable = false)
    private UUID customerId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private Kind kind;

    @Column(nullable = false, updatable = false)
    private String description;

    @Column(nullable = false, updatable = false)
    private BigDecimal amount;

    private Instant removedAt;
    private UUID removedBy;

    protected OrderCost() {
    }

    OrderCost(UUID orderId, UUID customerId, Kind kind, String description, BigDecimal amount) {
        this.orderId = orderId;
        this.customerId = customerId;
        this.kind = kind;
        this.description = description;
        this.amount = amount;
    }

    void remove(UUID by, Instant at) {
        this.removedBy = by;
        this.removedAt = at;
    }

    boolean isRemoved() {
        return removedAt != null;
    }

    Map<String, Object> auditView() {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("orderId", orderId);
        view.put("kind", kind);
        view.put("description", description);
        view.put("amount", amount);
        view.put("removedAt", removedAt);
        return view;
    }

    UUID getOrderId() { return orderId; }
    Kind getKind() { return kind; }
    String getDescription() { return description; }
    BigDecimal getAmount() { return amount; }
}

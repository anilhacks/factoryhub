package com.efactory.hub.finance.internal;

import com.efactory.hub.shared.persistence.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** Money received from the client against an order (ST-23.1). Never deleted: voided with a reason. */
@Entity
@Table(name = "receipt", schema = "finance")
class Receipt extends AuditedEntity {

    enum Method { BANK_TRANSFER, CHEQUE, UPI, CASH, OTHER }

    @Column(nullable = false, updatable = false)
    private UUID orderId;

    @Column(nullable = false, updatable = false)
    private UUID customerId;

    @Column(nullable = false, updatable = false)
    private BigDecimal amount;

    @Column(nullable = false, updatable = false)
    private LocalDate receivedOn;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private Method method;

    @Column(nullable = false, updatable = false)
    private String reference;

    private String note;
    private Instant voidedAt;
    private UUID voidedBy;
    private String voidReason;

    protected Receipt() {
    }

    Receipt(UUID orderId, UUID customerId, BigDecimal amount, LocalDate receivedOn, Method method, String reference,
            String note) {
        this.orderId = orderId;
        this.customerId = customerId;
        this.amount = amount;
        this.receivedOn = receivedOn;
        this.method = method;
        this.reference = reference;
        this.note = note;
    }

    void voidIt(String reason, UUID by, Instant at) {
        this.voidReason = reason;
        this.voidedBy = by;
        this.voidedAt = at;
    }

    boolean isVoided() {
        return voidedAt != null;
    }

    Map<String, Object> auditView() {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("orderId", orderId);
        view.put("amount", amount);
        view.put("receivedOn", receivedOn);
        view.put("method", method);
        view.put("reference", reference);
        view.put("note", note);
        view.put("voidedAt", voidedAt);
        view.put("voidReason", voidReason);
        return view;
    }

    UUID getOrderId() { return orderId; }
    UUID getCustomerId() { return customerId; }
    BigDecimal getAmount() { return amount; }
    LocalDate getReceivedOn() { return receivedOn; }
    Method getMethod() { return method; }
    String getReference() { return reference; }
    String getNote() { return note; }
    Instant getVoidedAt() { return voidedAt; }
    UUID getVoidedBy() { return voidedBy; }
    String getVoidReason() { return voidReason; }
}

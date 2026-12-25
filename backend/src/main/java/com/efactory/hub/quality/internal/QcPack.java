package com.efactory.hub.quality.internal;

import com.efactory.hub.shared.persistence.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** The QC documents sent to the client for approval (ST-22.6); APPROVED is "QC docs approved" (FR-WF-02). */
@Entity
@Table(name = "qc_pack", schema = "quality")
class QcPack extends AuditedEntity {

    enum Status { SENT, APPROVED, RETURNED }

    @Column(nullable = false, updatable = false)
    private UUID orderId;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status;
    @Column(nullable = false)
    private Instant sentAt;
    private UUID sentBy;
    private Instant decidedAt;
    private UUID decidedBy;
    private String clientComment;

    protected QcPack() {
    }

    QcPack(UUID orderId) {
        this.orderId = orderId;
    }

    void send(UUID by) {
        this.status = Status.SENT;
        this.sentAt = Instant.now();
        this.sentBy = by;
        this.decidedAt = null;
        this.decidedBy = null;
        this.clientComment = null;
    }

    void decide(boolean approved, String comment, UUID by) {
        this.status = approved ? Status.APPROVED : Status.RETURNED;
        this.clientComment = comment;
        this.decidedAt = Instant.now();
        this.decidedBy = by;
    }

    Map<String, Object> auditView() {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("status", status);
        view.put("clientComment", clientComment);
        return view;
    }

    UUID getOrderId() { return orderId; }
    Status getStatus() { return status; }
    Instant getSentAt() { return sentAt; }
    Instant getDecidedAt() { return decidedAt; }
    String getClientComment() { return clientComment; }
}

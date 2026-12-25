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

/** The QAP of an order (ST-22.1, ST-22.2): written by Quality, approved by the client (D-64). */
@Entity
@Table(name = "qap", schema = "quality")
class Qap extends AuditedEntity {

    enum Status { DRAFT, SENT, APPROVED, RETURNED }

    @Column(nullable = false, updatable = false)
    private UUID orderId;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status = Status.DRAFT;
    @Column(nullable = false)
    private int revision;
    private String notes;
    private Instant sentAt;
    private UUID sentBy;
    private Instant decidedAt;
    private UUID decidedBy;
    private String clientComment;

    protected Qap() {
    }

    Qap(UUID orderId) {
        this.orderId = orderId;
    }

    /** A change to an approved QAP starts the next revision, which the client approves again. */
    void edit(String notes) {
        if (status == Status.APPROVED) {
            revision++;
        }
        this.notes = notes;
        this.status = Status.DRAFT;
    }

    void send(UUID by) {
        this.status = Status.SENT;
        this.sentAt = Instant.now();
        this.sentBy = by;
        this.decidedAt = null;
        this.decidedBy = null;
        this.clientComment = null;
    }

    void decide(boolean approved, UUID by, String comment) {
        this.status = approved ? Status.APPROVED : Status.RETURNED;
        this.decidedAt = Instant.now();
        this.decidedBy = by;
        this.clientComment = comment;
    }

    Map<String, Object> auditView() {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("status", status);
        view.put("revision", revision);
        view.put("notes", notes);
        view.put("clientComment", clientComment);
        return view;
    }

    UUID getOrderId() { return orderId; }
    Status getStatus() { return status; }
    int getRevision() { return revision; }
    String getNotes() { return notes; }
    Instant getSentAt() { return sentAt; }
    Instant getDecidedAt() { return decidedAt; }
    UUID getDecidedBy() { return decidedBy; }
    String getClientComment() { return clientComment; }
}

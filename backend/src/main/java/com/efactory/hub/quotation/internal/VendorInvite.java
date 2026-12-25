package com.efactory.hub.quotation.internal;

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

/** One vendor asked to quote one RFQ (ST-17.2). */
@Entity
@Table(name = "vendor_invite", schema = "quote")
class VendorInvite extends AuditedEntity {

    enum Status { INVITED, QUOTED, DECLINED, CLOSED }

    @Column(nullable = false, updatable = false)
    private UUID rfqId;

    @Column(nullable = false, updatable = false)
    private UUID vendorId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status;

    @Column(nullable = false)
    private Instant dueAt;

    private String instructions;

    @Column(nullable = false)
    private Instant invitedAt;

    private UUID invitedBy;

    @Column(nullable = false)
    private boolean outdated;

    private String outdatedNote;
    private Instant remindedAt;
    private String declinedReason;
    private String closedReason;

    protected VendorInvite() {
    }

    VendorInvite(UUID rfqId, UUID vendorId) {
        this.rfqId = rfqId;
        this.vendorId = vendorId;
        this.status = Status.INVITED;
    }

    /** Sent, or sent again: a new due date and instructions; a vendor that declined is asked again. */
    void send(Instant dueAt, String instructions, UUID by, Instant now) {
        this.dueAt = dueAt;
        this.instructions = instructions;
        this.invitedAt = now;
        this.invitedBy = by;
        this.outdated = false;
        this.outdatedNote = null;
        this.remindedAt = null;
        if (status == Status.DECLINED || status == Status.CLOSED) {
            status = Status.INVITED;
            declinedReason = null;
            closedReason = null;
        }
    }

    void quoted() {
        status = Status.QUOTED;
    }

    void decline(String reason) {
        status = Status.DECLINED;
        declinedReason = reason;
    }

    void close(String reason) {
        status = Status.CLOSED;
        closedReason = reason;
    }

    void outdated(String note) {
        outdated = true;
        outdatedNote = outdatedNote == null ? note : outdatedNote + "; " + note;
    }

    void reminded(Instant at) {
        remindedAt = at;
    }

    boolean open() {
        return status == Status.INVITED || status == Status.QUOTED;
    }

    Map<String, Object> auditView() {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("vendorId", vendorId);
        view.put("status", status);
        view.put("dueAt", dueAt);
        view.put("instructions", instructions);
        view.put("outdated", outdated);
        view.put("declinedReason", declinedReason);
        view.put("closedReason", closedReason);
        return view;
    }

    UUID getRfqId() {
        return rfqId;
    }

    UUID getVendorId() {
        return vendorId;
    }

    Status getStatus() {
        return status;
    }

    Instant getDueAt() {
        return dueAt;
    }

    String getInstructions() {
        return instructions;
    }

    Instant getInvitedAt() {
        return invitedAt;
    }

    boolean isOutdated() {
        return outdated;
    }

    String getOutdatedNote() {
        return outdatedNote;
    }

    Instant getRemindedAt() {
        return remindedAt;
    }

    String getDeclinedReason() {
        return declinedReason;
    }

    String getClosedReason() {
        return closedReason;
    }
}

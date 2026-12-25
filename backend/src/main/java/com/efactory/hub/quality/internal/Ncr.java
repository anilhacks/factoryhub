package com.efactory.hub.quality.internal;

import com.efactory.hub.quality.HoldPoint;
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

/**
 * Non-conformance report opened by a failed inspection (ST-22.5, D-65). Rework or reject asks for a re-inspection;
 * use-as-is needs the client's concession.
 */
@Entity
@Table(name = "ncr", schema = "quality")
class Ncr extends AuditedEntity {

    enum Status { OPEN, AWAITING_REINSPECTION, AWAITING_CLIENT, CLOSED }

    enum Disposition { REWORK, REJECT, USE_AS_IS }

    enum ClientDecision { ACCEPTED, REFUSED }

    @Column(nullable = false, updatable = false)
    private String ncrNumber;
    @Column(nullable = false, updatable = false)
    private UUID orderId;
    @Column(nullable = false, updatable = false)
    private UUID vendorPoId;
    @Column(nullable = false, updatable = false)
    private UUID inspectionId;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private HoldPoint holdPoint;
    @Column(nullable = false)
    private String description;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status = Status.OPEN;
    @Enumerated(EnumType.STRING)
    private Disposition disposition;
    private String dispositionReason;
    private Instant decidedAt;
    private UUID decidedBy;
    @Enumerated(EnumType.STRING)
    private ClientDecision clientDecision;
    private String clientComment;
    private Instant clientDecidedAt;
    private UUID clientDecidedBy;
    private UUID reinspectionId;
    private String outcome;
    private Instant closedAt;

    protected Ncr() {
    }

    Ncr(String ncrNumber, Inspection inspection, String description) {
        this.ncrNumber = ncrNumber;
        this.orderId = inspection.getOrderId();
        this.vendorPoId = inspection.getVendorPoId();
        this.inspectionId = inspection.getId();
        this.holdPoint = inspection.getHoldPoint();
        this.description = description;
    }

    void dispose(Disposition disposition, String reason, UUID by, UUID reinspectionId) {
        this.disposition = disposition;
        this.dispositionReason = reason;
        this.decidedAt = Instant.now();
        this.decidedBy = by;
        this.reinspectionId = reinspectionId;
        this.clientDecision = null;
        this.status = disposition == Disposition.USE_AS_IS ? Status.AWAITING_CLIENT : Status.AWAITING_REINSPECTION;
    }

    void clientDecides(boolean accepted, String comment, UUID by) {
        this.clientDecision = accepted ? ClientDecision.ACCEPTED : ClientDecision.REFUSED;
        this.clientComment = comment;
        this.clientDecidedAt = Instant.now();
        this.clientDecidedBy = by;
        if (accepted) {
            close("Accepted as is by the client");
        } else {
            this.status = Status.OPEN;
        }
    }

    void close(String outcome) {
        this.status = Status.CLOSED;
        this.outcome = outcome;
        this.closedAt = Instant.now();
    }

    /** Whether this NCR clears its hold point: closed with the client's concession. */
    boolean conceded() {
        return status == Status.CLOSED && clientDecision == ClientDecision.ACCEPTED;
    }

    Map<String, Object> auditView() {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("ncrNumber", ncrNumber);
        view.put("status", status);
        view.put("disposition", disposition);
        view.put("dispositionReason", dispositionReason);
        view.put("clientDecision", clientDecision);
        view.put("clientComment", clientComment);
        view.put("reinspectionId", reinspectionId);
        view.put("outcome", outcome);
        return view;
    }

    String getNcrNumber() { return ncrNumber; }
    UUID getOrderId() { return orderId; }
    UUID getVendorPoId() { return vendorPoId; }
    UUID getInspectionId() { return inspectionId; }
    HoldPoint getHoldPoint() { return holdPoint; }
    String getDescription() { return description; }
    Status getStatus() { return status; }
    Disposition getDisposition() { return disposition; }
    String getDispositionReason() { return dispositionReason; }
    Instant getDecidedAt() { return decidedAt; }
    ClientDecision getClientDecision() { return clientDecision; }
    String getClientComment() { return clientComment; }
    UUID getReinspectionId() { return reinspectionId; }
    String getOutcome() { return outcome; }
    Instant getClosedAt() { return closedAt; }
}

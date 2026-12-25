package com.efactory.hub.rfq.internal;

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

/** A query thread between factoryHub and the customer on an RFQ or one of its parts (ST-16.2). */
@Entity
@Table(name = "query", schema = "rfq")
class RfqQuery extends AuditedEntity {

    enum Status { OPEN, CLOSED }

    /** Who wrote: factoryHub staff (engineers, Sales) or the customer's users. */
    enum Side { STAFF, CUSTOMER }

    @Column(nullable = false, updatable = false)
    private UUID rfqId;

    private UUID partId;

    @Column(nullable = false)
    private String subject;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private Side raisedSide;

    private UUID raisedBy;

    @Column(nullable = false, updatable = false)
    private Instant raisedAt;

    private Instant answeredAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Side lastMessageSide;

    @Column(nullable = false)
    private Instant lastMessageAt;

    private Instant closedAt;
    private UUID closedBy;

    protected RfqQuery() {
    }

    RfqQuery(UUID rfqId, UUID partId, String subject, Side side, UUID raisedBy, Instant now) {
        this.rfqId = rfqId;
        this.partId = partId;
        this.subject = subject;
        this.status = Status.OPEN;
        this.raisedSide = side;
        this.raisedBy = raisedBy;
        this.raisedAt = now;
        this.lastMessageSide = side;
        this.lastMessageAt = now;
    }

    void message(Side side, Instant at) {
        if (answeredAt == null && side != raisedSide) {
            answeredAt = at;
        }
        lastMessageSide = side;
        lastMessageAt = at;
    }

    void close(UUID by, Instant at) {
        status = Status.CLOSED;
        closedBy = by;
        closedAt = at;
    }

    void reopen() {
        status = Status.OPEN;
        closedBy = null;
        closedAt = null;
    }

    Map<String, Object> auditView() {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("partId", partId);
        view.put("subject", subject);
        view.put("status", status);
        view.put("lastMessageSide", lastMessageSide);
        view.put("closedAt", closedAt);
        return view;
    }

    UUID getRfqId() {
        return rfqId;
    }

    UUID getPartId() {
        return partId;
    }

    String getSubject() {
        return subject;
    }

    Status getStatus() {
        return status;
    }

    Side getRaisedSide() {
        return raisedSide;
    }

    UUID getRaisedBy() {
        return raisedBy;
    }

    Instant getRaisedAt() {
        return raisedAt;
    }

    Instant getAnsweredAt() {
        return answeredAt;
    }

    Side getLastMessageSide() {
        return lastMessageSide;
    }

    Instant getLastMessageAt() {
        return lastMessageAt;
    }

    Instant getClosedAt() {
        return closedAt;
    }

    UUID getClosedBy() {
        return closedBy;
    }
}

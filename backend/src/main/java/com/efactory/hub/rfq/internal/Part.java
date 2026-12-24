package com.efactory.hub.rfq.internal;

import com.efactory.hub.shared.persistence.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.util.UUID;

/** A part of a multi-part RFQ (FR-CO-10); its data is on {@link PartRevision}s. */
@Entity
@Table(name = "part", schema = "rfq")
class Part extends AuditedEntity {

    @Column(nullable = false, updatable = false)
    private UUID rfqId;

    @Column(nullable = false, updatable = false)
    private int position;

    @Column(nullable = false)
    private int currentRevision;

    @Column(nullable = false)
    private boolean removed;

    protected Part() {
    }

    Part(UUID rfqId, int position) {
        this.rfqId = rfqId;
        this.position = position;
        this.currentRevision = 1;
    }

    /** P-01, P-02 ...: the part's name towards vendors, never the customer's part number. */
    String label() {
        return String.format("P-%02d", position);
    }

    void revised(int revision) {
        this.currentRevision = revision;
    }

    void remove() {
        this.removed = true;
    }

    UUID getRfqId() {
        return rfqId;
    }

    int getPosition() {
        return position;
    }

    int getCurrentRevision() {
        return currentRevision;
    }

    boolean isRemoved() {
        return removed;
    }
}

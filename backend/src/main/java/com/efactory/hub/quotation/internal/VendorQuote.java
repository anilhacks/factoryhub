package com.efactory.hub.quotation.internal;

import com.efactory.hub.shared.persistence.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** A vendor's quote on an invite (ST-17.4): one per invite, its lines replaced on each change. */
@Entity
@Table(name = "vendor_quote", schema = "quote")
class VendorQuote extends AuditedEntity {

    @Column(nullable = false, updatable = false)
    private UUID inviteId;

    private String remarks;

    @Column(nullable = false)
    private Instant submittedAt;

    private UUID submittedBy;

    @Column(nullable = false)
    private int edition;

    protected VendorQuote() {
    }

    VendorQuote(UUID inviteId) {
        this.inviteId = inviteId;
    }

    void submit(String remarks, UUID by, Instant now) {
        this.remarks = remarks;
        this.submittedBy = by;
        this.submittedAt = now;
        this.edition++;
    }

    UUID getInviteId() {
        return inviteId;
    }

    String getRemarks() {
        return remarks;
    }

    Instant getSubmittedAt() {
        return submittedAt;
    }

    int getEdition() {
        return edition;
    }
}

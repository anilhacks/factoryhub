package com.efactory.hub.vendor.internal;

import com.efactory.hub.shared.persistence.AssignedIdEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** One status change of a vendor, kept for the onboarding timeline and reports. */
@Entity
@Table(name = "vendor_status_history", schema = "vendor")
public class VendorStatusHistory extends AssignedIdEntity {

    @Column(nullable = false)
    private UUID vendorId;

    @Enumerated(EnumType.STRING)
    private VendorStatus fromStatus;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private VendorStatus toStatus;

    private String reason;

    @Column(nullable = false)
    private Instant changedAt;

    private UUID changedBy;

    protected VendorStatusHistory() {
    }

    public VendorStatusHistory(UUID vendorId, VendorStatus fromStatus, VendorStatus toStatus, String reason,
            Instant changedAt, UUID changedBy) {
        this.vendorId = vendorId;
        this.fromStatus = fromStatus;
        this.toStatus = toStatus;
        this.reason = reason;
        this.changedAt = changedAt;
        this.changedBy = changedBy;
    }

    public VendorStatus getFromStatus() {
        return fromStatus;
    }

    public VendorStatus getToStatus() {
        return toStatus;
    }

    public String getReason() {
        return reason;
    }

    public Instant getChangedAt() {
        return changedAt;
    }
}

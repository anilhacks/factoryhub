package com.efactory.hub.vendor.internal;

import com.efactory.hub.shared.persistence.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * A machine the vendor declares (FR-VO-01: type, make, model, quantity, bed size, precision; ST-09.2).
 * The desk screener accepts the claim or queries it (FR-VO-03).
 */
@Entity
@Table(name = "machine", schema = "vendor")
public class Machine extends AuditedEntity {

    public static final String PENDING = "PENDING";
    public static final String ACCEPTED = "ACCEPTED";
    public static final String QUERIED = "QUERIED";

    @Column(nullable = false, updatable = false)
    private UUID vendorId;

    @Column(nullable = false)
    private String machineType;

    @Column(nullable = false)
    private String make;

    private String model;
    private int quantity;
    private String bedSize;
    private String precisionNote;

    @Column(nullable = false)
    private String claimStatus;

    private String claimNote;
    private UUID reviewedBy;
    private Instant reviewedAt;

    // Technical audit (FR-VO-09): only verified machines are used for matching (FR-VO-16).
    private boolean auditVerified;
    private String verifiedPrecision;
    private String calibrationStatus;
    private java.time.LocalDate calibrationDue;
    private Instant verifiedAt;

    protected Machine() {
    }

    public Machine(UUID vendorId) {
        this.vendorId = vendorId;
        this.claimStatus = PENDING;
    }

    /** A changed machine needs the screener to look at it again. */
    public void update(String machineType, String make, String model, int quantity, String bedSize,
            String precisionNote) {
        this.machineType = machineType;
        this.make = make;
        this.model = model;
        this.quantity = quantity;
        this.bedSize = bedSize;
        this.precisionNote = precisionNote;
        this.claimStatus = PENDING;
        this.reviewedBy = null;
        this.reviewedAt = null;
    }

    public void review(String status, String note, UUID by, Instant now) {
        this.claimStatus = status;
        this.claimNote = note;
        this.reviewedBy = by;
        this.reviewedAt = now;
    }

    /** What the technical audit found; replaces any earlier finding. */
    public void auditResult(boolean verified, String precision, String calibrationStatus,
            java.time.LocalDate calibrationDue, Instant now) {
        this.auditVerified = verified;
        this.verifiedPrecision = precision;
        this.calibrationStatus = calibrationStatus;
        this.calibrationDue = calibrationDue;
        this.verifiedAt = now;
    }

    public boolean isAuditVerified() {
        return auditVerified;
    }

    public String getVerifiedPrecision() {
        return verifiedPrecision;
    }

    public String getCalibrationStatus() {
        return calibrationStatus;
    }

    public java.time.LocalDate getCalibrationDue() {
        return calibrationDue;
    }

    public Instant getVerifiedAt() {
        return verifiedAt;
    }

    public Map<String, Object> auditView() {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("machineType", machineType);
        view.put("make", make);
        view.put("model", model);
        view.put("quantity", quantity);
        view.put("bedSize", bedSize);
        view.put("precision", precisionNote);
        view.put("claimStatus", claimStatus);
        view.put("claimNote", claimNote);
        view.put("auditVerified", auditVerified);
        view.put("verifiedPrecision", verifiedPrecision);
        view.put("calibrationStatus", calibrationStatus);
        view.put("calibrationDue", calibrationDue);
        return view;
    }

    public UUID getVendorId() {
        return vendorId;
    }

    public String getMachineType() {
        return machineType;
    }

    public String getMake() {
        return make;
    }

    public String getModel() {
        return model;
    }

    public int getQuantity() {
        return quantity;
    }

    public String getBedSize() {
        return bedSize;
    }

    public String getPrecisionNote() {
        return precisionNote;
    }

    public String getClaimStatus() {
        return claimStatus;
    }

    public String getClaimNote() {
        return claimNote;
    }
}

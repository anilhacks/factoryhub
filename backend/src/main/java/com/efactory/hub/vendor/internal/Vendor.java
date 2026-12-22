package com.efactory.hub.vendor.internal;

import com.efactory.hub.shared.persistence.AuditedEntity;
import com.efactory.hub.shared.text.Normalise;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** A vendor company. Registration records basic details only (D-17); the full application follows. */
@Entity
@Table(name = "vendor", schema = "vendor")
public class Vendor extends AuditedEntity {

    @Column(nullable = false)
    private String companyName;

    @Column(nullable = false)
    private String companyNameKey;

    @Column(nullable = false)
    private String gstin;

    @Column(nullable = false)
    private String factoryLocation;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private VendorStatus status;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private CompanySource source;

    private UUID invitedBy;
    private boolean duplicateFlag;
    private String duplicateReason;

    // Full application (FR-VO-01, D-25)
    private String legalName;
    private String pan;
    private String udyamNumber;
    private String factoryAddress;
    private String factoryCity;
    private String factoryState;
    private String factoryPincode;
    private String bankAccountName;
    private String bankAccountNumber;
    private String bankIfsc;
    private String bankName;
    private Instant applicationSubmittedAt;
    private String missingItems;
    private String returnReason;
    private String rejectionReason;

    // Desk screening (FR-VO-03)
    private String gstinCheckStatus;
    private String gstinLegalName;
    private String panCheckStatus;
    private String panLegalName;
    private Integer nameMatchScore;
    private Instant taxIdsCheckedAt;
    private UUID tierId;
    private String screeningNote;
    private Instant screenedAt;
    private UUID screenedBy;

    // Validation and activation (D-33)
    private String vendorNumber;
    private Instant technicallyApprovedAt;
    private Instant commercialsAgreedAt;
    private Instant activatedAt;

    protected Vendor() {
    }

    public Vendor(String companyName, String gstin, String factoryLocation, CompanySource source, UUID invitedBy) {
        this.companyName = companyName;
        this.companyNameKey = Normalise.companyKey(companyName);
        this.gstin = gstin;
        this.factoryLocation = factoryLocation;
        this.status = VendorStatus.APPLIED;
        this.source = source;
        this.invitedBy = invitedBy;
    }

    public void flagPossibleDuplicate(String reason) {
        this.duplicateFlag = true;
        this.duplicateReason = reason;
    }

    public void updateApplication(String legalName, String pan, String udyamNumber, String factoryAddress,
            String factoryCity, String factoryState, String factoryPincode, String bankAccountName,
            String bankAccountNumber, String bankIfsc, String bankName) {
        if (!java.util.Objects.equals(this.pan, pan) || !java.util.Objects.equals(this.legalName, legalName)) {
            recordTaxIdCheck(null, null, null, null, null, null);
        }
        this.legalName = legalName;
        this.pan = pan;
        this.udyamNumber = udyamNumber;
        this.factoryAddress = factoryAddress;
        this.factoryCity = factoryCity;
        this.factoryState = factoryState;
        this.factoryPincode = factoryPincode;
        this.bankAccountName = bankAccountName;
        this.bankAccountNumber = bankAccountNumber;
        this.bankIfsc = bankIfsc;
        this.bankName = bankName;
    }

    public void recordTaxIdCheck(String gstinStatus, String gstinName, String panStatus, String panName,
            Integer nameMatch, Instant now) {
        this.gstinCheckStatus = gstinStatus;
        this.gstinLegalName = gstinName;
        this.panCheckStatus = panStatus;
        this.panLegalName = panName;
        this.nameMatchScore = nameMatch;
        this.taxIdsCheckedAt = now;
    }

    /** Sets the status a workflow action returned (ST-02.1). */
    public void moveTo(VendorStatus status, Instant now) {
        this.status = status;
        switch (status) {
            case TECHNICALLY_APPROVED -> technicallyApprovedAt = now;
            case COMMERCIALS_AGREED -> commercialsAgreedAt = now;
            case ACTIVE -> activatedAt = now;
            default -> {
            }
        }
    }

    /** The Vendor ID (FR-VO-16, D-35); issued once, at activation. */
    public void issueVendorNumber(String number) {
        if (vendorNumber != null) {
            throw new IllegalStateException("Vendor " + getId() + " already has Vendor ID " + vendorNumber);
        }
        this.vendorNumber = number;
    }

    public void submitted(Instant now) {
        this.applicationSubmittedAt = now;
        this.missingItems = null;
        this.returnReason = null;
    }

    public void incomplete(List<String> missing) {
        this.applicationSubmittedAt = null;
        this.missingItems = String.join("\n", missing);
    }

    public void returned(String reason) {
        this.applicationSubmittedAt = null;
        this.returnReason = reason;
    }

    public void rejected(String reason) {
        this.rejectionReason = reason;
    }

    public void screening(UUID tierId, String note) {
        this.tierId = tierId;
        this.screeningNote = note;
    }

    public void screened(UUID by, Instant now) {
        this.screenedBy = by;
        this.screenedAt = now;
    }

    /** The vendor may change the application: before first submission, or after it came back. */
    public boolean isApplicationOpen() {
        return status == VendorStatus.DOCUMENTS_INCOMPLETE
                || (status == VendorStatus.APPLIED && applicationSubmittedAt == null);
    }

    /** Waiting for desk screening. */
    public boolean isAwaitingScreening() {
        return status == VendorStatus.APPLIED && applicationSubmittedAt != null;
    }

    public Map<String, Object> applicationAuditView() {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("status", status);
        view.put("legalName", legalName);
        view.put("pan", pan);
        view.put("udyamNumber", udyamNumber);
        view.put("factoryAddress", factoryAddress);
        view.put("factoryCity", factoryCity);
        view.put("factoryState", factoryState);
        view.put("factoryPincode", factoryPincode);
        view.put("bankAccountName", bankAccountName);
        view.put("bankAccountNumber", bankAccountNumber == null ? null
                : "****" + bankAccountNumber.substring(Math.max(0, bankAccountNumber.length() - 4)));
        view.put("bankIfsc", bankIfsc);
        view.put("bankName", bankName);
        view.put("gstinCheckStatus", gstinCheckStatus);
        view.put("panCheckStatus", panCheckStatus);
        view.put("nameMatchScore", nameMatchScore);
        view.put("tierId", tierId);
        view.put("screeningNote", screeningNote);
        view.put("vendorNumber", vendorNumber);
        return view;
    }

    public Map<String, Object> auditView() {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("companyName", companyName);
        view.put("gstin", gstin);
        view.put("factoryLocation", factoryLocation);
        view.put("status", status);
        view.put("source", source);
        view.put("invitedBy", invitedBy);
        view.put("duplicateFlag", duplicateFlag);
        view.put("duplicateReason", duplicateReason);
        return view;
    }

    public String getCompanyName() {
        return companyName;
    }

    public String getGstin() {
        return gstin;
    }

    public String getFactoryLocation() {
        return factoryLocation;
    }

    public CompanySource getSource() {
        return source;
    }

    public String getDuplicateReason() {
        return duplicateReason;
    }

    public String getLegalName() {
        return legalName;
    }

    public String getPan() {
        return pan;
    }

    public String getUdyamNumber() {
        return udyamNumber;
    }

    public String getFactoryAddress() {
        return factoryAddress;
    }

    public String getFactoryCity() {
        return factoryCity;
    }

    public String getFactoryState() {
        return factoryState;
    }

    public String getFactoryPincode() {
        return factoryPincode;
    }

    public String getBankAccountName() {
        return bankAccountName;
    }

    public String getBankAccountNumber() {
        return bankAccountNumber;
    }

    public String getBankIfsc() {
        return bankIfsc;
    }

    public String getBankName() {
        return bankName;
    }

    public Instant getApplicationSubmittedAt() {
        return applicationSubmittedAt;
    }

    public List<String> getMissingItems() {
        return missingItems == null || missingItems.isBlank() ? List.of() : List.of(missingItems.split("\n"));
    }

    public String getReturnReason() {
        return returnReason;
    }

    public String getRejectionReason() {
        return rejectionReason;
    }

    public String getGstinCheckStatus() {
        return gstinCheckStatus;
    }

    public String getGstinLegalName() {
        return gstinLegalName;
    }

    public String getPanCheckStatus() {
        return panCheckStatus;
    }

    public String getPanLegalName() {
        return panLegalName;
    }

    public Integer getNameMatchScore() {
        return nameMatchScore;
    }

    public Instant getTaxIdsCheckedAt() {
        return taxIdsCheckedAt;
    }

    public UUID getTierId() {
        return tierId;
    }

    public String getScreeningNote() {
        return screeningNote;
    }

    public Instant getScreenedAt() {
        return screenedAt;
    }

    public VendorStatus getStatus() {
        return status;
    }

    public String getVendorNumber() {
        return vendorNumber;
    }

    public Instant getTechnicallyApprovedAt() {
        return technicallyApprovedAt;
    }

    public Instant getCommercialsAgreedAt() {
        return commercialsAgreedAt;
    }

    public Instant getActivatedAt() {
        return activatedAt;
    }

    public boolean isDuplicateFlag() {
        return duplicateFlag;
    }
}

package com.efactory.hub.customer.internal;

import com.efactory.hub.shared.persistence.AuditedEntity;
import com.efactory.hub.shared.text.Normalise;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** A customer company; it starts as a Lead with a Lead Number (ST-05.3, D-18). */
@Entity
@Table(name = "customer", schema = "customer")
public class Customer extends AuditedEntity {

    @Column(nullable = false, updatable = false)
    private String leadNumber;

    @Column(nullable = false)
    private String companyName;

    @Column(nullable = false)
    private String companyNameKey;

    @Column(nullable = false)
    private String primaryIndustry;

    @Column(nullable = false)
    private String location;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private CustomerStatus status;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private CompanySource source;

    private UUID invitedBy;
    private boolean duplicateFlag;
    private String duplicateReason;

    // KYC (FR-CO-02, FR-CO-03)
    private String legalName;
    private String gstin;
    private String pan;
    private String cin;
    private String bankAccountName;
    private String bankAccountNumber;
    private String bankIfsc;
    private String bankName;
    private Instant kycSubmittedAt;
    private Instant kycVerifiedAt;
    private String kycRejectionReason;
    private String gstinCheckStatus;
    private String gstinLegalName;
    private String panCheckStatus;
    private String panLegalName;
    private Integer nameMatchScore;
    private Instant taxIdsCheckedAt;

    // Activation (EP-07, EP-08)
    private String customerNumber;
    private UUID rmUserId;
    private UUID engineerUserId;
    @Enumerated(EnumType.STRING)
    private PaymentTerms paymentTerms;
    private Instant paymentTermsAcceptedAt;
    private UUID paymentTermsAcceptedBy;
    private Instant profiledAt;
    private Instant activatedAt;

    protected Customer() {
    }

    public Customer(String leadNumber, String companyName, String primaryIndustry, String location,
            CompanySource source, UUID invitedBy) {
        this.leadNumber = leadNumber;
        this.companyName = companyName;
        this.companyNameKey = Normalise.companyKey(companyName);
        this.primaryIndustry = primaryIndustry;
        this.location = location;
        this.status = CustomerStatus.LEAD;
        this.source = source;
        this.invitedBy = invitedBy;
    }

    public void flagPossibleDuplicate(String reason) {
        this.duplicateFlag = true;
        this.duplicateReason = reason;
    }

    public void updateKycProfile(String legalName, String gstin, String pan, String cin, String bankAccountName,
            String bankAccountNumber, String bankIfsc, String bankName) {
        if (!java.util.Objects.equals(this.gstin, gstin) || !java.util.Objects.equals(this.pan, pan)
                || !java.util.Objects.equals(this.legalName, legalName)) {
            clearTaxIdCheck();
        }
        this.legalName = legalName;
        this.gstin = gstin;
        this.pan = pan;
        this.cin = cin;
        this.bankAccountName = bankAccountName;
        this.bankAccountNumber = bankAccountNumber;
        this.bankIfsc = bankIfsc;
        this.bankName = bankName;
    }

    public void recordTaxIdCheck(String gstinStatus, String gstinName, String panStatus, String panName,
            int nameMatch, Instant now) {
        this.gstinCheckStatus = gstinStatus;
        this.gstinLegalName = gstinName;
        this.panCheckStatus = panStatus;
        this.panLegalName = panName;
        this.nameMatchScore = nameMatch;
        this.taxIdsCheckedAt = now;
    }

    private void clearTaxIdCheck() {
        this.gstinCheckStatus = null;
        this.gstinLegalName = null;
        this.panCheckStatus = null;
        this.panLegalName = null;
        this.nameMatchScore = null;
        this.taxIdsCheckedAt = null;
    }

    /** Sets the status a workflow action returned (ST-02.1); never called with a status of its own choosing. */
    public void moveTo(CustomerStatus status, Instant now) {
        this.status = status;
        switch (status) {
            case KYC_SUBMITTED -> {
                this.kycSubmittedAt = now;
                this.kycRejectionReason = null;
            }
            case KYC_VERIFIED -> this.kycVerifiedAt = now;
            case PROFILED -> this.profiledAt = now;
            case ACCOUNT_ACTIVE -> this.activatedAt = now;
            default -> {
            }
        }
    }

    /** The Customer ID, issued once at activation (ST-08.4). */
    public void issueCustomerNumber(String number) {
        if (customerNumber != null) {
            throw new IllegalStateException("Customer " + getId() + " already has an ID");
        }
        this.customerNumber = number;
    }

    public void assignRm(UUID userId) {
        this.rmUserId = userId;
    }

    public void assignEngineer(UUID userId) {
        this.engineerUserId = userId;
    }

    public void acceptPaymentTerms(PaymentTerms terms, UUID by, Instant now) {
        this.paymentTerms = terms;
        this.paymentTermsAcceptedBy = by;
        this.paymentTermsAcceptedAt = now;
    }

    /** Snapshot of the activation data for the audit trail. */
    public Map<String, Object> accountAuditView() {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("status", status);
        view.put("customerNumber", customerNumber);
        view.put("rmUserId", rmUserId);
        view.put("engineerUserId", engineerUserId);
        view.put("paymentTerms", paymentTerms);
        return view;
    }

    public void kycRejected(String reason) {
        this.kycRejectionReason = reason;
    }

    public Map<String, Object> kycAuditView() {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("status", status);
        view.put("legalName", legalName);
        view.put("gstin", gstin);
        view.put("pan", pan);
        view.put("cin", cin);
        view.put("bankAccountName", bankAccountName);
        view.put("bankAccountNumber", bankAccountNumber == null ? null : "****" + last4(bankAccountNumber));
        view.put("bankIfsc", bankIfsc);
        view.put("bankName", bankName);
        view.put("gstinCheckStatus", gstinCheckStatus);
        view.put("panCheckStatus", panCheckStatus);
        view.put("nameMatchScore", nameMatchScore);
        return view;
    }

    private static String last4(String value) {
        return value.length() <= 4 ? value : value.substring(value.length() - 4);
    }

    public Map<String, Object> auditView() {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("leadNumber", leadNumber);
        view.put("companyName", companyName);
        view.put("primaryIndustry", primaryIndustry);
        view.put("location", location);
        view.put("status", status);
        view.put("source", source);
        view.put("invitedBy", invitedBy);
        view.put("duplicateFlag", duplicateFlag);
        view.put("duplicateReason", duplicateReason);
        return view;
    }

    public String getLeadNumber() {
        return leadNumber;
    }

    public String getCompanyName() {
        return companyName;
    }

    public String getPrimaryIndustry() {
        return primaryIndustry;
    }

    public String getLocation() {
        return location;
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

    public String getGstin() {
        return gstin;
    }

    public String getPan() {
        return pan;
    }

    public String getCin() {
        return cin;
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

    public Instant getKycSubmittedAt() {
        return kycSubmittedAt;
    }

    public Instant getKycVerifiedAt() {
        return kycVerifiedAt;
    }

    public String getKycRejectionReason() {
        return kycRejectionReason;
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

    public CustomerStatus getStatus() {
        return status;
    }

    public UUID getInvitedBy() {
        return invitedBy;
    }

    public String getCustomerNumber() {
        return customerNumber;
    }

    public UUID getRmUserId() {
        return rmUserId;
    }

    public UUID getEngineerUserId() {
        return engineerUserId;
    }

    public PaymentTerms getPaymentTerms() {
        return paymentTerms;
    }

    public Instant getPaymentTermsAcceptedAt() {
        return paymentTermsAcceptedAt;
    }

    public Instant getProfiledAt() {
        return profiledAt;
    }

    public Instant getActivatedAt() {
        return activatedAt;
    }

    public boolean isDuplicateFlag() {
        return duplicateFlag;
    }
}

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

/**
 * An enquiry or RFQ (FR-OR-01, FR-CO-10): raised by a customer in the portal, or captured by Sales for a client
 * who may not have registered yet (then {@code customerId} is empty until they do).
 */
@Entity
@Table(name = "rfq", schema = "rfq")
class Rfq extends AuditedEntity {

    enum Source { PORTAL, SALES }

    private String leadNumber;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private Source source;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private RfqStatus status;

    private UUID customerId;

    @Column(nullable = false)
    private String title;

    private String requirements;

    @Column(nullable = false)
    private String companyName;

    private String gstin;
    private String contactName;
    private String contactEmail;
    private String contactMobile;
    private String poNumber;
    private UUID poFileId;
    private UUID salesOwnerId;
    private UUID engineerUserId;
    private Instant reviewDueAt;
    private Instant submittedAt;

    protected Rfq() {
    }

    /** A customer's draft RFQ in the portal (ST-14.3). */
    static Rfq draft(UUID customerId, String companyName, String gstin, String contactName, String contactEmail,
            String contactMobile, UUID salesOwnerId) {
        Rfq rfq = new Rfq();
        rfq.source = Source.PORTAL;
        rfq.status = RfqStatus.DRAFT;
        rfq.customerId = customerId;
        rfq.companyName = companyName;
        rfq.gstin = gstin;
        rfq.contactName = contactName;
        rfq.contactEmail = contactEmail;
        rfq.contactMobile = contactMobile;
        rfq.salesOwnerId = salesOwnerId;
        rfq.title = "New RFQ";
        return rfq;
    }

    /** An enquiry Sales captured (ST-14.1). */
    static Rfq enquiry(String leadNumber, UUID salesOwnerId) {
        Rfq rfq = new Rfq();
        rfq.source = Source.SALES;
        rfq.status = RfqStatus.LEAD_CREATED;
        rfq.leadNumber = leadNumber;
        rfq.salesOwnerId = salesOwnerId;
        return rfq;
    }

    void details(String title, String requirements, String poNumber, UUID poFileId) {
        this.title = title;
        this.requirements = requirements;
        this.poNumber = poNumber;
        this.poFileId = poFileId;
    }

    void client(String companyName, String gstin, String contactName, String contactEmail, String contactMobile) {
        this.companyName = companyName;
        this.gstin = gstin;
        this.contactName = contactName;
        this.contactEmail = contactEmail;
        this.contactMobile = contactMobile;
    }

    void linkCustomer(UUID customerId) {
        this.customerId = customerId;
    }

    void leadNumber(String leadNumber) {
        if (this.leadNumber == null) {
            this.leadNumber = leadNumber;
        }
    }

    void moveTo(RfqStatus status) {
        this.status = status;
    }

    void submitted(Instant at, Instant reviewDueAt) {
        this.submittedAt = at;
        this.reviewDueAt = reviewDueAt;
    }

    void engineer(UUID engineerUserId) {
        this.engineerUserId = engineerUserId;
    }

    void salesOwner(UUID salesOwnerId) {
        if (this.salesOwnerId == null) {
            this.salesOwnerId = salesOwnerId;
        }
    }

    /** What the audit log keeps of the RFQ. */
    Map<String, Object> auditView() {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("leadNumber", leadNumber);
        view.put("status", status);
        view.put("customerId", customerId);
        view.put("title", title);
        view.put("requirements", requirements);
        view.put("companyName", companyName);
        view.put("gstin", gstin);
        view.put("contactName", contactName);
        view.put("contactEmail", contactEmail);
        view.put("contactMobile", contactMobile);
        view.put("poNumber", poNumber);
        view.put("poFileId", poFileId);
        view.put("salesOwnerId", salesOwnerId);
        view.put("engineerUserId", engineerUserId);
        return view;
    }

    String getLeadNumber() {
        return leadNumber;
    }

    Source getSource() {
        return source;
    }

    RfqStatus getStatus() {
        return status;
    }

    UUID getCustomerId() {
        return customerId;
    }

    String getTitle() {
        return title;
    }

    String getRequirements() {
        return requirements;
    }

    String getCompanyName() {
        return companyName;
    }

    String getGstin() {
        return gstin;
    }

    String getContactName() {
        return contactName;
    }

    String getContactEmail() {
        return contactEmail;
    }

    String getContactMobile() {
        return contactMobile;
    }

    String getPoNumber() {
        return poNumber;
    }

    UUID getPoFileId() {
        return poFileId;
    }

    UUID getSalesOwnerId() {
        return salesOwnerId;
    }

    UUID getEngineerUserId() {
        return engineerUserId;
    }

    Instant getReviewDueAt() {
        return reviewDueAt;
    }

    Instant getSubmittedAt() {
        return submittedAt;
    }
}

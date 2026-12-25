package com.efactory.hub.quotation.internal;

import com.efactory.hub.shared.persistence.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * One version of the quotation for an RFQ (ST-18.1, ST-18.2, ST-18.5). Revision 0 is the first; a revision
 * keeps the Quotation Number. Cost and margin are factoryHub's own and never reach the customer (FR-CF-02).
 */
@Entity
@Table(name = "quotation", schema = "quote")
class Quotation extends AuditedEntity {

    enum Status {
        /** Being priced by Sales. */
        DRAFT,
        /** The margin is below the threshold: waiting for an approver (D-53). */
        AWAITING_APPROVAL,
        /** With the client. */
        SENT,
        ACCEPTED,
        REJECTED,
        REVISION_REQUESTED,
        /** A later revision was sent. */
        SUPERSEDED,
        /** The enquiry was closed (lost). */
        CLOSED;

        /** Versions the client has received. */
        static final Set<Status> SENT_TO_CLIENT = Set.of(SENT, ACCEPTED, REJECTED, REVISION_REQUESTED, SUPERSEDED,
                CLOSED);
        /** Versions still being prepared. */
        static final Set<Status> OPEN = Set.of(DRAFT, AWAITING_APPROVAL);
    }

    @Column(nullable = false, updatable = false)
    private UUID rfqId;

    @Column(nullable = false, updatable = false)
    private UUID customerId;

    private String number;

    @Column(nullable = false, updatable = false)
    private int revision;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status;

    @Column(nullable = false)
    private LocalDate validUntil;

    private String paymentTerms;
    private String deliveryTerms;
    private String notes;

    @Column(nullable = false)
    private BigDecimal logisticsCharge = BigDecimal.ZERO;

    @Column(nullable = false)
    private BigDecimal logisticsGstPercent;

    @Column(nullable = false)
    private BigDecimal partsTotal = BigDecimal.ZERO;

    @Column(nullable = false)
    private BigDecimal subtotal = BigDecimal.ZERO;

    @Column(nullable = false)
    private BigDecimal gstAmount = BigDecimal.ZERO;

    @Column(nullable = false)
    private BigDecimal total = BigDecimal.ZERO;

    @Column(nullable = false)
    private BigDecimal costTotal = BigDecimal.ZERO;

    private BigDecimal lowestMarginPercent;

    @Column(nullable = false)
    private BigDecimal approvalThreshold;

    private Instant approvalRequestedAt;
    private UUID approvalRequestedBy;
    private Instant approvedAt;
    private UUID approvedBy;
    private String approvalNote;
    private String returnedNote;
    private Instant sentAt;
    private UUID sentBy;
    private UUID pdfFileId;
    private Integer templateVersion;
    private Instant decidedAt;
    private UUID decidedBy;
    private String decisionNote;
    private Instant expiryRemindedAt;

    protected Quotation() {
    }

    Quotation(UUID rfqId, UUID customerId, int revision, LocalDate validUntil, String paymentTerms,
            String deliveryTerms, BigDecimal logisticsGstPercent, BigDecimal approvalThreshold) {
        this.rfqId = rfqId;
        this.customerId = customerId;
        this.revision = revision;
        this.status = Status.DRAFT;
        this.validUntil = validUntil;
        this.paymentTerms = paymentTerms;
        this.deliveryTerms = deliveryTerms;
        this.logisticsGstPercent = logisticsGstPercent;
        this.approvalThreshold = approvalThreshold;
    }

    void edit(LocalDate validUntil, String paymentTerms, String deliveryTerms, String notes, BigDecimal logistics) {
        this.validUntil = validUntil;
        this.paymentTerms = paymentTerms;
        this.deliveryTerms = deliveryTerms;
        this.notes = notes;
        this.logisticsCharge = logistics;
    }

    void totals(BigDecimal partsTotal, BigDecimal subtotal, BigDecimal gstAmount, BigDecimal total,
            BigDecimal costTotal, BigDecimal lowestMarginPercent) {
        this.partsTotal = partsTotal;
        this.subtotal = subtotal;
        this.gstAmount = gstAmount;
        this.total = total;
        this.costTotal = costTotal;
        this.lowestMarginPercent = lowestMarginPercent;
    }

    /** True when a line's margin is below the threshold, so an approver must sign it off (D-53). */
    boolean needsApproval() {
        return lowestMarginPercent != null && lowestMarginPercent.compareTo(approvalThreshold) < 0;
    }

    void requestApproval(Instant at, UUID by) {
        this.status = Status.AWAITING_APPROVAL;
        this.approvalRequestedAt = at;
        this.approvalRequestedBy = by;
        this.returnedNote = null;
    }

    void approve(Instant at, UUID by, String note) {
        this.approvedAt = at;
        this.approvedBy = by;
        this.approvalNote = note;
    }

    void returnToDraft(String note) {
        this.status = Status.DRAFT;
        this.returnedNote = note;
        this.approvalRequestedAt = null;
        this.approvalRequestedBy = null;
    }

    void send(String number, Instant at, UUID by, UUID pdfFileId, int templateVersion) {
        this.number = number;
        this.status = Status.SENT;
        this.sentAt = at;
        this.sentBy = by;
        this.pdfFileId = pdfFileId;
        this.templateVersion = templateVersion;
    }

    void decide(Status outcome, Instant at, UUID by, String note) {
        this.status = outcome;
        this.decidedAt = at;
        this.decidedBy = by;
        this.decisionNote = note;
    }

    void moveTo(Status status) {
        this.status = status;
    }

    void expiryReminded(Instant at) {
        this.expiryRemindedAt = at;
    }

    /** QTN-000001-R0, or null before the first version is sent. */
    String displayNumber() {
        return number == null ? null : number + "-R" + revision;
    }

    boolean expired(LocalDate today) {
        return validUntil.isBefore(today);
    }

    Map<String, Object> auditView() {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("number", displayNumber());
        view.put("status", status.name());
        view.put("validUntil", validUntil);
        view.put("paymentTerms", paymentTerms);
        view.put("deliveryTerms", deliveryTerms);
        view.put("notes", notes);
        view.put("logisticsCharge", logisticsCharge);
        view.put("subtotal", subtotal);
        view.put("gstAmount", gstAmount);
        view.put("total", total);
        view.put("costTotal", costTotal);
        view.put("lowestMarginPercent", lowestMarginPercent);
        view.put("approvedBy", approvedBy);
        view.put("pdfFileId", pdfFileId);
        view.put("decisionNote", decisionNote);
        return view;
    }

    UUID getRfqId() {
        return rfqId;
    }

    UUID getCustomerId() {
        return customerId;
    }

    String getNumber() {
        return number;
    }

    int getRevision() {
        return revision;
    }

    Status getStatus() {
        return status;
    }

    LocalDate getValidUntil() {
        return validUntil;
    }

    String getPaymentTerms() {
        return paymentTerms;
    }

    String getDeliveryTerms() {
        return deliveryTerms;
    }

    String getNotes() {
        return notes;
    }

    BigDecimal getLogisticsCharge() {
        return logisticsCharge;
    }

    BigDecimal getLogisticsGstPercent() {
        return logisticsGstPercent;
    }

    BigDecimal getPartsTotal() {
        return partsTotal;
    }

    BigDecimal getSubtotal() {
        return subtotal;
    }

    BigDecimal getGstAmount() {
        return gstAmount;
    }

    BigDecimal getTotal() {
        return total;
    }

    BigDecimal getCostTotal() {
        return costTotal;
    }

    BigDecimal getLowestMarginPercent() {
        return lowestMarginPercent;
    }

    BigDecimal getApprovalThreshold() {
        return approvalThreshold;
    }

    Instant getApprovalRequestedAt() {
        return approvalRequestedAt;
    }

    UUID getApprovalRequestedBy() {
        return approvalRequestedBy;
    }

    Instant getApprovedAt() {
        return approvedAt;
    }

    UUID getApprovedBy() {
        return approvedBy;
    }

    String getApprovalNote() {
        return approvalNote;
    }

    String getReturnedNote() {
        return returnedNote;
    }

    Instant getSentAt() {
        return sentAt;
    }

    UUID getSentBy() {
        return sentBy;
    }

    UUID getPdfFileId() {
        return pdfFileId;
    }

    Instant getDecidedAt() {
        return decidedAt;
    }

    String getDecisionNote() {
        return decisionNote;
    }

    Instant getExpiryRemindedAt() {
        return expiryRemindedAt;
    }
}

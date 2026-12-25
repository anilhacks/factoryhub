package com.efactory.hub.order.internal;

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
import java.util.UUID;

/**
 * A purchase order to one vendor for its parts of an order (ST-20.2). The vendor knows it by PO Number and Ref No.
 * only. Payment follows the vendor's own terms, independent of the client's payment.
 */
@Entity
@Table(name = "vendor_po", schema = "orders")
class VendorPo extends AuditedEntity {

    enum Status { ISSUED, ACKNOWLEDGED, QUERY_RAISED, CANCELLED }

    @Column(nullable = false, updatable = false)
    private String poNumber;
    @Column(nullable = false, updatable = false)
    private UUID orderId;
    @Column(nullable = false, updatable = false)
    private UUID vendorId;
    private String refNo;
    private int releaseNo;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status;
    private LocalDate dueDate;
    private Integer paymentTermsDays;
    private String paymentTermsNote;
    private String instructions;
    private BigDecimal total;
    private Instant issuedAt;
    private UUID issuedBy;
    private Instant acknowledgedAt;
    private UUID acknowledgedBy;
    private String queryText;
    private Instant queryAt;
    private UUID queryBy;
    private String answerText;
    private Instant answeredAt;
    private UUID answeredBy;

    protected VendorPo() {
    }

    VendorPo(String poNumber, UUID orderId, UUID vendorId, String refNo, int releaseNo, LocalDate dueDate,
            Integer paymentTermsDays, String paymentTermsNote, String instructions, BigDecimal total, Instant issuedAt,
            UUID issuedBy) {
        this.poNumber = poNumber;
        this.orderId = orderId;
        this.vendorId = vendorId;
        this.refNo = refNo;
        this.releaseNo = releaseNo;
        this.status = Status.ISSUED;
        this.dueDate = dueDate;
        this.paymentTermsDays = paymentTermsDays;
        this.paymentTermsNote = paymentTermsNote;
        this.instructions = instructions;
        this.total = total;
        this.issuedAt = issuedAt;
        this.issuedBy = issuedBy;
    }

    void acknowledge(Instant at, UUID by) {
        this.status = Status.ACKNOWLEDGED;
        this.acknowledgedAt = at;
        this.acknowledgedBy = by;
    }

    void query(String text, Instant at, UUID by) {
        this.status = Status.QUERY_RAISED;
        this.queryText = text;
        this.queryAt = at;
        this.queryBy = by;
    }

    void answer(String text, Instant at, UUID by) {
        this.status = Status.ISSUED;
        this.answerText = text;
        this.answeredAt = at;
        this.answeredBy = by;
    }

    Map<String, Object> auditView() {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("poNumber", poNumber);
        view.put("vendorId", vendorId);
        view.put("refNo", refNo);
        view.put("releaseNo", releaseNo);
        view.put("status", status);
        view.put("dueDate", dueDate);
        view.put("paymentTermsDays", paymentTermsDays);
        view.put("paymentTermsNote", paymentTermsNote);
        view.put("instructions", instructions);
        view.put("total", total);
        view.put("acknowledgedAt", acknowledgedAt);
        view.put("queryText", queryText);
        view.put("answerText", answerText);
        return view;
    }

    String getPoNumber() { return poNumber; }
    UUID getOrderId() { return orderId; }
    UUID getVendorId() { return vendorId; }
    String getRefNo() { return refNo; }
    int getReleaseNo() { return releaseNo; }
    Status getStatus() { return status; }
    LocalDate getDueDate() { return dueDate; }
    Integer getPaymentTermsDays() { return paymentTermsDays; }
    String getPaymentTermsNote() { return paymentTermsNote; }
    String getInstructions() { return instructions; }
    BigDecimal getTotal() { return total; }
    Instant getIssuedAt() { return issuedAt; }
    UUID getIssuedBy() { return issuedBy; }
    Instant getAcknowledgedAt() { return acknowledgedAt; }
    UUID getAcknowledgedBy() { return acknowledgedBy; }
    String getQueryText() { return queryText; }
    Instant getQueryAt() { return queryAt; }
    String getAnswerText() { return answerText; }
    Instant getAnsweredAt() { return answeredAt; }
}

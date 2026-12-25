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
 * A client's order against its accepted quotation (ST-19.1, ST-19.2). Totals, terms and lines are copied from the
 * quotation when the PO arrives and never change after; the status moves only through the order workflow.
 */
@Entity
@Table(name = "sales_order", schema = "orders")
class SalesOrder extends AuditedEntity {

    enum Status { PO_RECEIVED, PO_RETURNED, CONFIRMED, ACCEPTED_BY_OPERATIONS, VENDOR_PO_ISSUED, IN_PRODUCTION, DISPATCHED,
        DELIVERED, CANCELLED }

    enum PoSource { PORTAL, SALES }

    private String orderNumber;

    @Column(nullable = false, updatable = false)
    private UUID rfqId;

    @Column(nullable = false, updatable = false)
    private UUID customerId;

    @Column(nullable = false, updatable = false)
    private UUID quotationId;

    @Column(nullable = false, updatable = false)
    private String quotationNumber;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private PoSource poSource;

    private String poNumber;
    private LocalDate poDate;
    private BigDecimal poValue;
    private UUID poFileId;
    private String poNote;
    private BigDecimal poDifferencePercent;
    private boolean poFlagged;
    private String returnedNote;
    private String confirmNote;
    private Instant confirmedAt;
    private UUID confirmedBy;
    private Instant acceptedAt;
    private UUID acceptedBy;
    private String handoverNotes;
    private String cancelledReason;
    private BigDecimal partsTotal;
    private BigDecimal logisticsCharge;
    private BigDecimal subtotal;
    private BigDecimal gstAmount;
    private BigDecimal total;
    private String paymentTerms;
    private String deliveryTerms;

    protected SalesOrder() {
    }

    SalesOrder(UUID rfqId, UUID customerId, UUID quotationId, String quotationNumber, PoSource poSource,
            BigDecimal partsTotal, BigDecimal logisticsCharge, BigDecimal subtotal, BigDecimal gstAmount,
            BigDecimal total, String paymentTerms, String deliveryTerms) {
        this.rfqId = rfqId;
        this.customerId = customerId;
        this.quotationId = quotationId;
        this.quotationNumber = quotationNumber;
        this.status = Status.PO_RECEIVED;
        this.poSource = poSource;
        this.partsTotal = partsTotal;
        this.logisticsCharge = logisticsCharge;
        this.subtotal = subtotal;
        this.gstAmount = gstAmount;
        this.total = total;
        this.paymentTerms = paymentTerms;
        this.deliveryTerms = deliveryTerms;
    }

    void po(String number, LocalDate date, BigDecimal value, UUID fileId, String note, BigDecimal differencePercent,
            boolean flagged) {
        this.poNumber = number;
        this.poDate = date;
        this.poValue = value;
        this.poFileId = fileId;
        this.poNote = note;
        this.poDifferencePercent = differencePercent;
        this.poFlagged = flagged;
    }

    void moveTo(Status next) {
        this.status = next;
    }

    void returned(String note) {
        this.returnedNote = note;
    }

    void confirm(String number, Instant at, UUID by, String note) {
        this.orderNumber = number;
        this.confirmedAt = at;
        this.confirmedBy = by;
        this.confirmNote = note;
    }

    void accept(Instant at, UUID by, String notes) {
        this.acceptedAt = at;
        this.acceptedBy = by;
        this.handoverNotes = notes;
    }

    void cancel(String reason) {
        this.cancelledReason = reason;
    }

    Map<String, Object> auditView() {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("orderNumber", orderNumber);
        view.put("status", status);
        view.put("quotationNumber", quotationNumber);
        view.put("poSource", poSource);
        view.put("poNumber", poNumber);
        view.put("poDate", poDate);
        view.put("poValue", poValue);
        view.put("poFileId", poFileId);
        view.put("poNote", poNote);
        view.put("poDifferencePercent", poDifferencePercent);
        view.put("poFlagged", poFlagged);
        view.put("returnedNote", returnedNote);
        view.put("confirmNote", confirmNote);
        view.put("confirmedAt", confirmedAt);
        view.put("confirmedBy", confirmedBy);
        view.put("acceptedAt", acceptedAt);
        view.put("acceptedBy", acceptedBy);
        view.put("handoverNotes", handoverNotes);
        view.put("cancelledReason", cancelledReason);
        view.put("total", total);
        return view;
    }

    String getOrderNumber() { return orderNumber; }
    UUID getRfqId() { return rfqId; }
    UUID getCustomerId() { return customerId; }
    UUID getQuotationId() { return quotationId; }
    String getQuotationNumber() { return quotationNumber; }
    Status getStatus() { return status; }
    PoSource getPoSource() { return poSource; }
    String getPoNumber() { return poNumber; }
    LocalDate getPoDate() { return poDate; }
    BigDecimal getPoValue() { return poValue; }
    UUID getPoFileId() { return poFileId; }
    String getPoNote() { return poNote; }
    BigDecimal getPoDifferencePercent() { return poDifferencePercent; }
    boolean isPoFlagged() { return poFlagged; }
    String getReturnedNote() { return returnedNote; }
    String getConfirmNote() { return confirmNote; }
    Instant getConfirmedAt() { return confirmedAt; }
    UUID getConfirmedBy() { return confirmedBy; }
    Instant getAcceptedAt() { return acceptedAt; }
    UUID getAcceptedBy() { return acceptedBy; }
    String getHandoverNotes() { return handoverNotes; }
    String getCancelledReason() { return cancelledReason; }
    BigDecimal getPartsTotal() { return partsTotal; }
    BigDecimal getLogisticsCharge() { return logisticsCharge; }
    BigDecimal getSubtotal() { return subtotal; }
    BigDecimal getGstAmount() { return gstAmount; }
    BigDecimal getTotal() { return total; }
    String getPaymentTerms() { return paymentTerms; }
    String getDeliveryTerms() { return deliveryTerms; }
}

package com.efactory.hub.finance.internal;

import com.efactory.hub.shared.persistence.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * A vendor's invoice for a PO (ST-23.3, D-69): due by the PO's payment terms once its inspection has passed,
 * independent of the client's payment (FR-PS-20). Rejected invoices stay; one live invoice per PO.
 */
@Entity
@Table(name = "vendor_payable", schema = "finance")
class VendorPayable extends AuditedEntity {

    enum Status { SUBMITTED, REJECTED, PAID }

    @Column(nullable = false, updatable = false)
    private UUID vendorPoId;

    @Column(nullable = false, updatable = false)
    private UUID orderId;

    @Column(nullable = false, updatable = false)
    private UUID vendorId;

    @Column(nullable = false, updatable = false)
    private String invoiceNumber;

    @Column(nullable = false, updatable = false)
    private LocalDate invoiceDate;

    @Column(nullable = false, updatable = false)
    private BigDecimal taxableAmount;

    @Column(nullable = false, updatable = false)
    private BigDecimal gstAmount;

    @Column(updatable = false)
    private UUID invoiceFileId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status;

    private String rejectedReason;
    private LocalDate paidOn;
    private String paymentReference;

    protected VendorPayable() {
    }

    VendorPayable(UUID vendorPoId, UUID orderId, UUID vendorId, String invoiceNumber, LocalDate invoiceDate,
            BigDecimal taxableAmount, BigDecimal gstAmount, UUID invoiceFileId) {
        this.vendorPoId = vendorPoId;
        this.orderId = orderId;
        this.vendorId = vendorId;
        this.invoiceNumber = invoiceNumber;
        this.invoiceDate = invoiceDate;
        this.taxableAmount = taxableAmount;
        this.gstAmount = gstAmount;
        this.invoiceFileId = invoiceFileId;
        this.status = Status.SUBMITTED;
    }

    void reject(String reason) {
        this.status = Status.REJECTED;
        this.rejectedReason = reason;
    }

    void paid(LocalDate on, String reference) {
        this.status = Status.PAID;
        this.paidOn = on;
        this.paymentReference = reference;
    }

    BigDecimal total() {
        return taxableAmount.add(gstAmount);
    }

    Map<String, Object> auditView() {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("vendorPoId", vendorPoId);
        view.put("invoiceNumber", invoiceNumber);
        view.put("invoiceDate", invoiceDate);
        view.put("taxableAmount", taxableAmount);
        view.put("gstAmount", gstAmount);
        view.put("invoiceFileId", invoiceFileId);
        view.put("status", status);
        view.put("rejectedReason", rejectedReason);
        view.put("paidOn", paidOn);
        view.put("paymentReference", paymentReference);
        return view;
    }

    UUID getVendorPoId() { return vendorPoId; }
    UUID getOrderId() { return orderId; }
    UUID getVendorId() { return vendorId; }
    String getInvoiceNumber() { return invoiceNumber; }
    LocalDate getInvoiceDate() { return invoiceDate; }
    BigDecimal getTaxableAmount() { return taxableAmount; }
    BigDecimal getGstAmount() { return gstAmount; }
    UUID getInvoiceFileId() { return invoiceFileId; }
    Status getStatus() { return status; }
    String getRejectedReason() { return rejectedReason; }
    LocalDate getPaidOn() { return paidOn; }
    String getPaymentReference() { return paymentReference; }
}

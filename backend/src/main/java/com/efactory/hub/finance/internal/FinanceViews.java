package com.efactory.hub.finance.internal;

import com.efactory.hub.documents.FileInfo;
import com.efactory.hub.finance.OrderPayments.PaymentPosition;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Requests and views of the finance API (EP-23). Client views never carry a vendor or a cost (FR-CF-02). */
final class FinanceViews {

    private FinanceViews() {
    }

    // ---- Inputs -------------------------------------------------------------------------------------------

    record ReceiptInput(@NotNull @DecimalMin("0.01") @Digits(integer = 12, fraction = 2) BigDecimal amount,
            @NotNull @PastOrPresent LocalDate receivedOn, @NotBlank @Size(max = 20) String method,
            @NotBlank @Size(max = 100) String reference, @Size(max = 1000) String note) {
    }

    record FinanceReasonInput(@NotBlank @Size(max = 1000) String reason) {
    }

    record CostInput(@NotBlank @Size(max = 20) String kind, @NotBlank @Size(max = 300) String description,
            @NotNull @DecimalMin("0.01") @Digits(integer = 12, fraction = 2) BigDecimal amount) {
    }

    /** A vendor's invoice for its PO; the file is required from the vendor, optional when Finance records it. */
    record InvoiceInput(@NotBlank @Size(max = 60) String invoiceNumber, @NotNull @PastOrPresent LocalDate invoiceDate,
            @NotNull @DecimalMin("0.01") @Digits(integer = 12, fraction = 2) BigDecimal taxableAmount,
            @NotNull @DecimalMin("0.00") @Digits(integer = 12, fraction = 2) BigDecimal gstAmount, UUID fileId) {
    }

    record PaidInput(@NotNull @PastOrPresent LocalDate paidOn, @NotBlank @Size(max = 100) String reference) {
    }

    // ---- Views --------------------------------------------------------------------------------------------

    @Schema(requiredProperties = {"id", "amount", "receivedOn", "method", "methodName", "reference", "voided",
            "createdAt"})
    record ReceiptView(UUID id, BigDecimal amount, LocalDate receivedOn, String method, String methodName,
            String reference, String note, boolean voided, String voidReason, Instant voidedAt, String voidedByName,
            String createdByName, Instant createdAt) {
    }

    @Schema(requiredProperties = {"id", "kind", "kindName", "description", "amount", "createdAt"})
    record CostView(UUID id, String kind, String kindName, String description, BigDecimal amount,
            String createdByName, Instant createdAt) {
    }

    @Schema(requiredProperties = {"poNumber", "vendorName", "total"})
    record MarginPoLine(String poNumber, String vendorName, BigDecimal total) {
    }

    /**
     * The order's margin (ST-23.4): revenue before GST, minus its vendor POs and other costs. Staff with
     * finance:view only.
     */
    @Schema(requiredProperties = {"revenue", "vendorCost", "otherCost", "margin", "vendorPos", "costs"})
    record MarginView(BigDecimal revenue, BigDecimal vendorCost, BigDecimal otherCost, BigDecimal margin,
            BigDecimal marginPercent, List<MarginPoLine> vendorPos, List<CostView> costs) {
    }

    /**
     * Payments of an order for staff (ST-23.1, ST-23.2).
     *
     * @param margin null without finance:view
     */
    @Schema(requiredProperties = {"orderId", "position", "paymentTerms", "receipts", "released", "mayManage"})
    record StaffPayments(UUID orderId, String orderNumber, PaymentPosition position, String paymentTerms,
            List<ReceiptView> receipts, boolean released, String releaseReason, Instant releasedAt,
            String releasedByName, Instant lastRequestedAt, boolean mayManage, MarginView margin) {
    }

    @Schema(requiredProperties = {"id", "amount", "receivedOn", "methodName", "reference"})
    record ClientReceipt(UUID id, BigDecimal amount, LocalDate receivedOn, String methodName, String reference) {
    }

    /** Payments of an order for the client: what is due and what was received; no vendor, no cost. */
    @Schema(requiredProperties = {"orderId", "position", "receipts"})
    record ClientPayments(UUID orderId, String orderNumber, PaymentPosition position, String paymentTerms,
            List<ClientReceipt> receipts) {
    }

    @Schema(requiredProperties = {"orderId", "orderNumber", "customerName", "status", "position"})
    record ReceivableRow(UUID orderId, String orderNumber, String customerName, String status,
            String clientStatusName, PaymentPosition position, Instant confirmedAt) {
    }

    @Schema(requiredProperties = {"id", "invoiceNumber", "invoiceDate", "taxableAmount", "gstAmount", "total",
            "status", "createdAt"})
    record InvoiceView(UUID id, String invoiceNumber, LocalDate invoiceDate, BigDecimal taxableAmount,
            BigDecimal gstAmount, BigDecimal total, FileInfo file, String status, String rejectedReason,
            LocalDate paidOn, String paymentReference, Instant createdAt) {
    }

    /**
     * A vendor PO and what is owed for it (ST-23.3, D-69).
     *
     * @param state           NO_INVOICE, WAITING_INSPECTION, SCHEDULED, OVERDUE or PAID
     * @param inspectionPassed when every hold point of the PO was cleared, or null
     * @param dueOn           the later of the invoice date and the inspection pass, plus the PO's terms days
     */
    @Schema(requiredProperties = {"vendorPoId", "poNumber", "orderId", "vendorName", "poTotal", "state",
            "stateName", "rejected"})
    record PayableRow(UUID vendorPoId, String poNumber, UUID orderId, String orderNumber, String refNo,
            String vendorName, String vendorNumber, BigDecimal poTotal, Integer termsDays, String termsNote,
            InvoiceView invoice, Instant inspectionPassed, LocalDate dueOn, String state, String stateName,
            List<InvoiceView> rejected) {
    }

    /** A vendor's view of payment for its own PO: no client, no other vendor. */
    @Schema(requiredProperties = {"poNumber", "poTotal", "state", "stateName", "inspectionPassed", "mayInvoice",
            "rejected"})
    record VendorPayment(String poNumber, BigDecimal poTotal, Integer termsDays, String termsNote,
            InvoiceView invoice, boolean inspectionPassed, LocalDate dueOn, String state, String stateName,
            boolean mayInvoice, List<InvoiceView> rejected) {
    }
}

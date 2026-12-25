package com.efactory.hub.order.internal;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Views and inputs of orders and vendor POs (EP-19, ST-20.1, ST-20.2). Three audiences, three sets of views:
 * staff see everything; the client sees its prices and never a vendor or a cost (FR-CF-02); a vendor sees its PO
 * by PO Number and Ref No. with no client data (FR-CF-01).
 */
final class OrderViews {

    private OrderViews() {
    }

    // ---- Staff --------------------------------------------------------------------------------------------

    @Schema(requiredProperties = {"id", "rfqId", "companyName", "status", "statusName", "poNumber", "poFlagged",
            "total", "createdAt", "updatedAt"})
    record OrderSummary(UUID id, String orderNumber, UUID rfqId, String leadNumber, String rfqTitle,
            String companyName, String status, String statusName, String poNumber, boolean poFlagged,
            BigDecimal total, Instant createdAt, Instant updatedAt) {
    }

    /**
     * @param vendorPoNumber the vendor PO the line is on, if one was issued
     */
    @Schema(requiredProperties = {"id", "partLabel", "partRevision", "description", "quantity", "unitPrice", "amount",
            "gstPercent", "leadTimeDays", "vendorId", "vendorName", "vendorUnitCost", "vendorAmount",
            "vendorLeadTimeDays"})
    record OrderLineView(UUID id, String partLabel, int partRevision, String description, int quantity,
            BigDecimal unitPrice, BigDecimal amount, BigDecimal gstPercent, int leadTimeDays, UUID vendorId,
            String vendorNumber, String vendorName, BigDecimal vendorUnitCost, BigDecimal vendorAmount,
            int vendorLeadTimeDays, String vendorPoNumber) {
    }

    @Schema(requiredProperties = {"partLabel", "partRevision", "description", "quantity", "unitPrice", "amount",
            "leadTimeDays"})
    record VendorPoLineView(String partLabel, int partRevision, String description, String material, int quantity,
            BigDecimal unitPrice, BigDecimal amount, int leadTimeDays) {
    }

    @Schema(requiredProperties = {"fileId", "fileName", "contentType"})
    record VendorPoFileView(UUID fileId, String fileName, String contentType) {
    }

    @Schema(requiredProperties = {"id", "poNumber", "vendorId", "vendorName", "refNo", "releaseNo", "status",
            "statusName", "dueDate", "total", "issuedAt", "lines", "files", "mayAnswer"})
    record VendorPoView(UUID id, String poNumber, UUID vendorId, String vendorNumber, String vendorName, String refNo,
            int releaseNo, String status, String statusName, LocalDate dueDate, Integer paymentTermsDays,
            String paymentTermsNote, String instructions, BigDecimal total, Instant issuedAt, String issuedByName,
            Instant acknowledgedAt, String queryText, Instant queryAt, String answerText, Instant answeredAt,
            List<VendorPoLineView> lines, List<VendorPoFileView> files, boolean mayAnswer) {
    }

    /**
     * A vendor PO Operations can issue: the order lines of one chosen vendor not yet on a PO.
     *
     * @param blockers why it cannot be issued now, empty when it can
     */
    @Schema(requiredProperties = {"vendorId", "vendorName", "partLabels", "total", "suggestedDueDate", "blockers"})
    record VendorPoDraft(UUID vendorId, String vendorNumber, String vendorName, List<String> partLabels,
            BigDecimal total, LocalDate suggestedDueDate, Integer paymentTermsDays, String paymentTermsNote,
            List<String> blockers) {
    }

    /**
     * @param poDifferencePercent how far the PO value is from the order total, in percent
     * @param poFlagged           the difference is beyond the tolerance; confirming needs a note (D-58)
     * @param actions             workflow actions the caller may take now
     * @param mayIssueVendorPos   the caller may issue vendor POs now
     */
    @Schema(requiredProperties = {"id", "rfqId", "companyName", "customerId", "quotationId", "quotationNumber",
            "status", "statusName", "poSource", "poNumber", "poDate", "poValue", "poDifferencePercent", "poFlagged",
            "tolerancePercent", "partsTotal", "logisticsCharge", "subtotal", "gstAmount", "total", "vendorCostTotal",
            "lines", "vendorPos", "drafts", "actions", "mayIssueVendorPos", "createdAt"})
    record OrderDetail(UUID id, String orderNumber, UUID rfqId, String leadNumber, String rfqTitle,
            String companyName, UUID customerId, UUID quotationId, String quotationNumber, String status,
            String statusName, String poSource, String poNumber, LocalDate poDate, BigDecimal poValue, UUID poFileId,
            String poNote, BigDecimal poDifferencePercent, boolean poFlagged, BigDecimal tolerancePercent,
            String returnedNote, String confirmNote, Instant confirmedAt, String confirmedByName, Instant acceptedAt,
            String acceptedByName, String handoverNotes, String cancelledReason, BigDecimal partsTotal,
            BigDecimal logisticsCharge, BigDecimal subtotal, BigDecimal gstAmount, BigDecimal total,
            BigDecimal vendorCostTotal, String paymentTerms, String deliveryTerms, List<OrderLineView> lines,
            List<VendorPoView> vendorPos, List<VendorPoDraft> drafts, List<String> actions,
            boolean mayIssueVendorPos, Instant createdAt) {
    }

    /** A client's PO: placed on the portal, or recorded by Sales when it came by email (ST-19.1). */
    record PoInput(@NotBlank @Size(max = 60) String poNumber, @NotNull LocalDate poDate,
            @NotNull @DecimalMin("0.01") @Digits(integer = 12, fraction = 2) BigDecimal poValue, UUID poFileId,
            @Size(max = 2000) String note) {
    }

    record OrderNoteInput(@Size(max = 2000) String note) {
    }

    record OrderReasonInput(@NotBlank @Size(max = 2000) String reason) {
    }

    record IssueVendorPoInput(@NotNull UUID vendorId, @NotNull LocalDate dueDate,
            @Size(max = 2000) String instructions) {
    }

    record VendorPoTextInput(@NotBlank @Size(max = 2000) String text) {
    }

    // ---- Client -------------------------------------------------------------------------------------------

    @Schema(requiredProperties = {"id", "rfqId", "status", "statusName", "poNumber", "total", "createdAt"})
    record ClientOrderSummary(UUID id, String orderNumber, UUID rfqId, String leadNumber, String rfqTitle,
            String status, String statusName, String poNumber, BigDecimal total, Instant createdAt) {
    }

    @Schema(requiredProperties = {"partLabel", "partRevision", "description", "quantity", "unitPrice", "amount",
            "gstPercent", "leadTimeDays"})
    record ClientOrderLine(String partLabel, int partRevision, String description, int quantity,
            BigDecimal unitPrice, BigDecimal amount, BigDecimal gstPercent, int leadTimeDays) {
    }

    /**
     * The order as the client sees it: its own prices and terms, never who makes the parts or what they cost.
     *
     * @param mayResubmit the PO was returned and the caller may send a corrected one
     */
    @Schema(requiredProperties = {"id", "rfqId", "quotationNumber", "status", "statusName", "poNumber", "poDate",
            "poValue", "partsTotal", "logisticsCharge", "subtotal", "gstAmount", "total", "mayResubmit", "lines",
            "createdAt"})
    record ClientOrder(UUID id, String orderNumber, UUID rfqId, String leadNumber, String rfqTitle,
            String quotationNumber, String status, String statusName, String poNumber, LocalDate poDate,
            BigDecimal poValue, UUID poFileId, String poNote, String returnedNote, BigDecimal partsTotal,
            BigDecimal logisticsCharge, BigDecimal subtotal, BigDecimal gstAmount, BigDecimal total,
            String paymentTerms, String deliveryTerms, Instant confirmedAt, boolean mayResubmit,
            List<ClientOrderLine> lines, Instant createdAt) {
    }

    // ---- Vendor -------------------------------------------------------------------------------------------

    @Schema(requiredProperties = {"poNumber", "refNo", "status", "statusName", "dueDate", "total", "issuedAt",
            "partCount"})
    record VendorPoSummary(String poNumber, String refNo, String status, String statusName, LocalDate dueDate,
            BigDecimal total, Instant issuedAt, int partCount) {
    }

    /**
     * A purchase order as its vendor sees it: by PO Number and Ref No. only, with the anonymised drawings.
     *
     * @param mayRespond the vendor may acknowledge it or raise a query now
     */
    @Schema(requiredProperties = {"poNumber", "refNo", "status", "statusName", "dueDate", "total", "issuedAt",
            "mayRespond", "lines", "files"})
    record VendorPoDetail(String poNumber, String refNo, String status, String statusName, LocalDate dueDate,
            Integer paymentTermsDays, String paymentTermsNote, String instructions, BigDecimal total,
            Instant issuedAt, Instant acknowledgedAt, String queryText, Instant queryAt, String answerText,
            Instant answeredAt, boolean mayRespond, List<VendorPoLineView> lines, List<VendorPoFileView> files) {
    }
}

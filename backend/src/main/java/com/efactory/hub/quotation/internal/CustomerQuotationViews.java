package com.efactory.hub.quotation.internal;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Views and inputs of customer quotations (EP-18). Staff views carry cost, margin and the chosen vendor; client
 * views carry prices, lead times and terms only, and never the word for who makes the parts (FR-CF-02).
 */
final class CustomerQuotationViews {

    private CustomerQuotationViews() {
    }

    // ---- Staff --------------------------------------------------------------------------------------------

    /**
     * @param vendorUnitCost  the chosen vendor's price per unit, INR excluding GST
     * @param unitCost        vendor cost plus material and inspection per unit
     * @param marginPercent   the margin Sales set, as a share of the price before GST (D-53)
     * @param actualMarginPercent the margin the rounded price gives
     * @param belowThreshold  the margin is below the approval threshold
     */
    @Schema(requiredProperties = {"id", "partId", "partLabel", "partRevision", "description", "quantity", "inviteId",
            "vendorName", "vendorUnitCost", "vendorLeadTimeDays", "materialPerUnit", "inspectionPerUnit", "unitCost",
            "marginPercent", "actualMarginPercent", "unitPrice", "amount", "gstPercent", "leadTimeDays",
            "belowThreshold"})
    record QuotationLineView(UUID id, UUID partId, String partLabel, int partRevision, String description,
            int quantity, UUID inviteId, String vendorNumber, String vendorName, BigDecimal vendorUnitCost,
            int vendorLeadTimeDays, BigDecimal materialPerUnit, BigDecimal inspectionPerUnit, BigDecimal unitCost,
            BigDecimal marginPercent, BigDecimal actualMarginPercent, BigDecimal unitPrice, BigDecimal amount,
            BigDecimal gstPercent, int leadTimeDays, boolean belowThreshold) {
    }

    /**
     * @param number          QTN-000001-R0, or null for a first version not yet sent
     * @param marginPercent   overall margin on the parts
     * @param editable        a draft the caller may change
     * @param maySend         the caller may send it (or send it for approval)
     * @param mayApprove      the caller may approve or return it (not the one who asked for approval)
     */
    @Schema(requiredProperties = {"id", "revision", "status", "statusName", "validUntil", "logisticsCharge",
            "logisticsGstPercent", "partsTotal", "subtotal", "gstAmount", "total", "costTotal", "marginPercent",
            "approvalThreshold", "approvalRequired", "expired", "editable", "maySend", "mayApprove", "mayDiscard",
            "lines"})
    record QuotationView(UUID id, String number, int revision, String status, String statusName,
            LocalDate validUntil, String paymentTerms, String deliveryTerms, String notes, BigDecimal logisticsCharge,
            BigDecimal logisticsGstPercent, BigDecimal partsTotal, BigDecimal subtotal, BigDecimal gstAmount,
            BigDecimal total, BigDecimal costTotal, BigDecimal marginPercent, BigDecimal lowestMarginPercent,
            BigDecimal approvalThreshold, boolean approvalRequired, Instant approvalRequestedAt,
            String approvalRequestedByName, Instant approvedAt, String approvedByName, String approvalNote,
            String returnedNote, Instant sentAt, String sentByName, UUID pdfFileId, Instant decidedAt,
            String decisionNote, boolean expired, boolean editable, boolean maySend, boolean mayApprove,
            boolean mayDiscard, List<QuotationLineView> lines) {
    }

    @Schema(requiredProperties = {"id", "kind", "note", "occurredAt", "recordedAt"})
    record QuoteActivityView(UUID id, String kind, String note, Instant occurredAt, Instant recordedAt,
            String recordedByName, String quotationNumber) {
    }

    @Schema(requiredProperties = {"code", "name"})
    record LostReasonChoice(String code, String name) {
    }

    @Schema(requiredProperties = {"reasonCode", "reasonName", "recordedAt"})
    record LostView(String reasonCode, String reasonName, String note, Instant recordedAt, String recordedByName) {
    }

    /**
     * Everything the RFQ's Quotation panel shows (staff only).
     *
     * @param startMissing why a quotation cannot be started now, empty when it can
     * @param unquotedParts parts without a chosen vendor, left out of a new quotation
     */
    @Schema(requiredProperties = {"rfqId", "rfqStatus", "mayPrepare", "mayApprove", "mayStart", "startMissing",
            "unquotedParts", "mayLog", "mayMarkLost", "defaultMarginPercent", "approvalBelowMarginPercent",
            "quotations", "activities", "lostReasons"})
    record QuotationPanel(UUID rfqId, String rfqStatus, boolean mayPrepare, boolean mayApprove, boolean mayStart,
            List<String> startMissing, List<String> unquotedParts, boolean mayLog, boolean mayMarkLost,
            BigDecimal defaultMarginPercent, BigDecimal approvalBelowMarginPercent, List<QuotationView> quotations,
            List<QuoteActivityView> activities, List<LostReasonChoice> lostReasons, LostView lost) {
    }

    /**
     * One enquiry's latest quotation in the back-office list.
     *
     * @param marginPercent overall margin on the parts (staff only)
     * @param versions      how many versions the enquiry has
     */
    @Schema(requiredProperties = {"id", "rfqId", "revision", "status", "statusName", "expired", "rfqStatus",
            "companyName", "total", "marginPercent", "validUntil", "updatedAt", "versions"})
    record QuotationSummary(UUID id, UUID rfqId, String number, int revision, String status, String statusName,
            boolean expired, String leadNumber, String rfqTitle, String rfqStatus, String companyName,
            BigDecimal total, BigDecimal marginPercent, LocalDate validUntil, Instant sentAt, Instant updatedAt,
            int versions) {
    }

    record QuotationLineInput(@NotNull UUID lineId, @NotBlank @Size(max = 500) String description,
            @NotNull @DecimalMin("0") @Digits(integer = 12, fraction = 2) BigDecimal materialPerUnit,
            @NotNull @DecimalMin("0") @Digits(integer = 12, fraction = 2) BigDecimal inspectionPerUnit,
            @NotNull @DecimalMin("-50") @DecimalMax("80") @Digits(integer = 3, fraction = 2) BigDecimal marginPercent,
            @NotNull @DecimalMin("0") @DecimalMax("28") @Digits(integer = 2, fraction = 2) BigDecimal gstPercent,
            @NotNull @Min(1) @Max(3650) Integer leadTimeDays) {
    }

    record QuotationInput(@NotNull LocalDate validUntil, @Size(max = 1000) String paymentTerms,
            @Size(max = 1000) String deliveryTerms, @Size(max = 2000) String notes,
            @NotNull @DecimalMin("0") @Digits(integer = 12, fraction = 2) BigDecimal logisticsCharge,
            @NotNull @Size(max = 200) List<@Valid @NotNull QuotationLineInput> lines) {
    }

    record QuotationNoteInput(@Size(max = 2000) String note) {
    }

    record QuoteActivityInput(@NotBlank @Size(max = 20) String kind, @NotBlank @Size(max = 2000) String note,
            Instant occurredAt) {
    }

    record MarkLostInput(@NotBlank @Size(max = 60) String reasonCode, @Size(max = 2000) String note) {
    }

    /** Admin settings (D-53 to D-56). */
    @Schema(requiredProperties = {"defaultMarginPercent", "approvalBelowMarginPercent", "validityDays", "gstPercent",
            "expiryReminderDays", "paymentTerms", "deliveryTerms", "mayEdit"})
    record QuotationSettingsView(BigDecimal defaultMarginPercent, BigDecimal approvalBelowMarginPercent,
            int validityDays, BigDecimal gstPercent, int expiryReminderDays, String paymentTerms,
            String deliveryTerms, boolean mayEdit) {
    }

    record QuotationSettingsInput(
            @NotNull @DecimalMin("0") @DecimalMax("80") @Digits(integer = 3, fraction = 2) BigDecimal defaultMarginPercent,
            @NotNull @DecimalMin("0") @DecimalMax("80") @Digits(integer = 3, fraction = 2) BigDecimal approvalBelowMarginPercent,
            @NotNull @Min(1) @Max(180) Integer validityDays,
            @NotNull @DecimalMin("0") @DecimalMax("28") @Digits(integer = 2, fraction = 2) BigDecimal gstPercent,
            @NotNull @Min(1) @Max(30) Integer expiryReminderDays,
            @NotBlank @Size(max = 1000) String paymentTerms, @NotBlank @Size(max = 1000) String deliveryTerms) {
    }

    @Schema(requiredProperties = {"id", "code", "name", "active", "sortOrder"})
    record LostReasonView(UUID id, String code, String name, boolean active, int sortOrder) {
    }

    record LostReasonInput(@NotBlank @Size(max = 120) String name, boolean active, int sortOrder) {
    }

    // ---- Client ------------------------------------------------------------------------------------------

    @Schema(requiredProperties = {"partLabel", "description", "quantity", "unitPrice", "amount", "gstPercent",
            "leadTimeDays"})
    record ClientQuoteLine(String partLabel, String description, int quantity, BigDecimal unitPrice,
            BigDecimal amount, BigDecimal gstPercent, int leadTimeDays) {
    }

    /**
     * A quotation as the client sees it: prices per unit in INR excluding GST.
     *
     * @param mayDecide the latest version, still with the client: it may accept (if not expired), reject or ask
     *                  for a revision
     */
    @Schema(requiredProperties = {"id", "number", "revision", "status", "statusName", "sentAt", "validUntil",
            "expired", "partsTotal", "logisticsCharge", "subtotal", "gstAmount", "total", "mayDecide", "lines"})
    record ClientQuote(UUID id, String number, int revision, String status, String statusName, Instant sentAt,
            LocalDate validUntil, boolean expired, BigDecimal partsTotal, BigDecimal logisticsCharge,
            BigDecimal subtotal, BigDecimal gstAmount, BigDecimal total, String paymentTerms, String deliveryTerms,
            String notes, UUID pdfFileId, Instant decidedAt, String decisionNote, boolean mayDecide,
            List<ClientQuoteLine> lines) {
    }

    @Schema(requiredProperties = {"rfqId", "quotes"})
    record ClientQuotes(UUID rfqId, List<ClientQuote> quotes) {
    }

    record ClientQuoteDecisionInput(@Size(max = 2000) String note) {
    }
}

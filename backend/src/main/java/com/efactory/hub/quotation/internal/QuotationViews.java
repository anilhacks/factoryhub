package com.efactory.hub.quotation.internal;

import com.efactory.hub.vendor.VendorDirectory.VendorCandidate;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Request and response bodies of the Quotation API. Staff views ({@code RfqVendor*}) name vendors and are never
 * shown to customers (FR-CF-02); vendor views ({@code VendorRfq*}) carry the Ref No. only and no client data
 * (FR-CF-01).
 */
final class QuotationViews {

    private QuotationViews() {
    }

    // ---- Shared ---------------------------------------------------------------------------------------

    /** @param outdated the line was quoted on an earlier revision of the part */
    @Schema(requiredProperties = {"partId", "partRevision", "feasibility", "outdated"})
    record QuoteLineView(UUID partId, int partRevision, String feasibility, BigDecimal unitPrice,
            Integer leadTimeDays, String remarks, boolean outdated) {
    }

    /** Prices are per unit in INR excluding GST; lead times in days (D-49). */
    @Schema(requiredProperties = {"submittedAt", "edition", "lines"})
    record QuoteView(Instant submittedAt, int edition, String remarks, List<QuoteLineView> lines) {
    }

    // ---- Staff (ST-17.1, ST-17.2, ST-17.5) ------------------------------------------------------------

    /** A part as vendors see it, with what the engineer requires of a vendor. */
    @Schema(requiredProperties = {"partId", "label", "revision", "requiredSkills", "feasibility"})
    record RfqVendorPart(UUID partId, String label, int revision, String description, Integer quantity,
            String material, String tolerance, String feasibility, List<String> requiredSkills) {
    }

    /**
     * A vendor that may be invited.
     *
     * @param matches       has every skill the parts require (ST-17.1, D-47)
     * @param missingSkills required skills it lacks
     * @param invited       already invited to this RFQ
     */
    @Schema(requiredProperties = {"vendor", "matches", "missingSkills", "invited"})
    record RfqVendorCandidate(VendorCandidate vendor, boolean matches, List<String> missingSkills,
            boolean invited) {
    }

    @Schema(requiredProperties = {"id", "vendorId", "vendorName", "status", "dueAt", "invitedAt", "outdated",
            "downloads"})
    record RfqVendorInvite(UUID id, UUID vendorId, String vendorNumber, String vendorName, String vendorStatusName,
            String status, Instant dueAt, String instructions, Instant invitedAt, boolean outdated,
            String outdatedNote, Instant remindedAt, String declinedReason, String closedReason, QuoteView quote,
            long downloads) {
    }

    @Schema(requiredProperties = {"partId", "inviteId", "selectedAt"})
    record RfqVendorSelection(UUID partId, UUID inviteId, String note, Instant selectedAt, String selectedByName) {
    }

    /**
     * Everything the RFQ's Vendors panel shows (staff only).
     *
     * @param released       anonymised drawings were released and not withdrawn
     * @param releaseCurrent the release covers the parts' current revisions
     * @param sendMissing    what stops sending to vendors now
     * @param canInvite      the caller may invite vendors now
     * @param canCompare     the caller may choose vendors and close the RFQ as not quoted now
     */
    @Schema(requiredProperties = {"rfqId", "status", "released", "releaseCurrent", "sendMissing", "canInvite",
            "canCompare", "requiredSkills", "parts", "candidates", "invites", "selections"})
    record RfqVendorPanel(UUID rfqId, String refNo, String status, boolean released, boolean releaseCurrent,
            Integer releaseNo, List<String> sendMissing, boolean canInvite, boolean canCompare,
            List<String> requiredSkills, List<RfqVendorPart> parts, List<RfqVendorCandidate> candidates,
            List<RfqVendorInvite> invites, List<RfqVendorSelection> selections) {
    }

    /**
     * @param dueDate quotes are due by the end of this day, India time (23:59 IST)
     */
    record VendorInviteInput(@NotNull @Size(min = 1, max = 50) List<@NotNull UUID> vendorIds,
            @NotNull LocalDate dueDate, @Size(max = 2000) String instructions) {
    }

    /** @param inviteId the vendor chosen for the part, or null to clear the choice */
    record PartSelectionInput(@NotNull UUID partId, UUID inviteId, @Size(max = 1000) String note) {
    }

    record VendorSelectionsInput(@NotNull @Size(min = 1, max = 200) List<@Valid @NotNull PartSelectionInput> parts) {
    }

    record NoQuoteInput(@NotBlank @Size(max = 2000) String reason) {
    }

    // ---- Vendor (ST-17.3, ST-17.4, ST-15.5) -----------------------------------------------------------

    /** @param watermarked downloads carry the Vendor ID and date (PDF and images); CAD files are logged only */
    @Schema(requiredProperties = {"fileId", "fileName", "contentType", "sizeBytes", "watermarked"})
    record VendorRfqFile(UUID fileId, String fileName, String contentType, long sizeBytes, boolean watermarked) {
    }

    @Schema(requiredProperties = {"partId", "label", "revision", "files"})
    record VendorRfqPart(UUID partId, String label, int revision, String description, Integer quantity,
            String material, String tolerance, List<VendorRfqFile> files) {
    }

    /** @param editable a quote may be submitted or changed now */
    @Schema(requiredProperties = {"refNo", "status", "dueAt", "invitedAt", "partCount", "outdated", "editable"})
    record VendorRfqSummary(String refNo, String status, Instant dueAt, Instant invitedAt, int partCount,
            boolean outdated, boolean editable, Instant quotedAt) {
    }

    /**
     * One RFQ as the vendor sees it: by Ref No., anonymised drawings only (FR-OR-06, FR-CF-01).
     *
     * @param drawingsAvailable false while factoryHub prepares updated drawings
     */
    @Schema(requiredProperties = {"refNo", "status", "dueAt", "invitedAt", "outdated", "editable", "mayDecline",
            "drawingsAvailable", "parts"})
    record VendorRfqDetail(String refNo, String status, Instant dueAt, String instructions, Instant invitedAt,
            boolean outdated, String outdatedNote, boolean editable, boolean mayDecline, boolean drawingsAvailable,
            String declinedReason, List<VendorRfqPart> parts, QuoteView quote) {
    }

    /**
     * @param feasibility CAN_MAKE, CAN_MAKE_WITH_CHANGES or CANNOT_MAKE
     * @param unitPrice   per unit, INR, excluding GST; required unless CANNOT_MAKE
     */
    record VendorQuoteLineInput(@NotNull UUID partId, @NotBlank @Size(max = 30) String feasibility,
            @Positive @Digits(integer = 12, fraction = 2) BigDecimal unitPrice,
            @Positive @Max(3650) Integer leadTimeDays, @Size(max = 1000) String remarks) {
    }

    /** One line for every part of the RFQ. */
    record VendorQuoteInput(@Size(max = 2000) String remarks,
            @NotNull @Size(min = 1, max = 200) List<@Valid @NotNull VendorQuoteLineInput> lines) {
    }

    record VendorDeclineInput(@NotBlank @Size(max = 1000) String reason) {
    }
}

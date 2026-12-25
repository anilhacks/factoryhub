package com.efactory.hub.rfq.internal;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.UUID;

/** Request bodies of the RFQ API. Optional numbers and flags are boxed so they may be left out. */
final class RfqInputs {

    private RfqInputs() {
    }

    record RfqDetailsInput(@NotBlank @Size(max = 200) String title, @Size(max = 4000) String requirements,
            @Size(max = 60) String poNumber, UUID poFileId) {
    }

    record RfqClientInput(@NotBlank @Size(max = 200) String companyName, @Size(max = 15) String gstin,
            @Size(max = 120) String contactName, @Email @Size(max = 254) String contactEmail,
            @Size(max = 20) String contactMobile) {
    }

    /** A Sales enquiry (ST-14.1): client details, what is wanted, optional PO. */
    record EnquiryInput(@NotNull @Valid RfqClientInput client, @NotNull @Valid RfqDetailsInput details) {
    }

    record RfqFileInput(@NotBlank @Size(max = 20) String kind, @NotNull UUID fileId) {
    }

    record RfqPartInput(@NotBlank @Size(max = 200) String name, @Size(max = 80) String customerPartNumber,
            @Size(max = 200) String material, @Positive @Max(10_000_000) Integer quantity,
            @Size(max = 500) String tolerance, @Size(max = 2000) String notes,
            @NotNull @Size(max = 30) List<@Valid RfqFileInput> files,
            @Size(max = 20) List<@Valid @NotNull PartChoiceInput> selections) {
    }

    /**
     * One configured part selection (material, process …; FR-CO-10A, D-67).
     *
     * @param codes     the chosen option codes from level 1 down; OTHER, last, for a value not listed
     * @param otherText what Other is, when chosen
     */
    record PartChoiceInput(@NotBlank @Size(max = 40) String key,
            @NotNull @Size(max = 10) List<@NotBlank @Size(max = 60) String> codes, @Size(max = 200) String otherText) {
    }

    /** A new revision of a part in engineering (ST-14.4): the complete new data, and why it changed. */
    record PartRevisionInput(@NotBlank @Size(max = 1000) String changeNote, @NotNull @Valid RfqPartInput part) {
    }

    record RfqActionInput(@NotBlank @Size(max = 40) String action, @Size(max = 2000) String reason) {
    }

    record RfqCustomerLinkInput(UUID customerId) {
    }

    record RfqEngineerInput(@NotNull UUID userId) {
    }

    /**
     * The engineer's review of a part (ST-16.1).
     *
     * @param feasibility       FEASIBLE, FEASIBLE_WITH_CHANGES or NOT_FEASIBLE
     * @param requiredSkills    skill tag codes a vendor needs, for the shortlist
     * @param vendorDescription what vendors read about the part: no client name, part number or other identity
     */
    record PartReviewInput(@NotBlank @Size(max = 30) String feasibility, @Size(max = 4000) String dfmNotes,
            @NotNull @Size(max = 20) List<@NotBlank @Size(max = 60) String> requiredSkills,
            @Size(max = 2000) String vendorDescription) {
    }

    @Schema(requiredProperties = {"x", "y", "width", "height"})
    record RfqMarkupAreaInput(@NotNull Double x, @NotNull Double y, @NotNull Double width, @NotNull Double height) {
    }

    /** Rectangles on one page of a PDF, JPG or PNG drawing of this RFQ. */
    record RfqMarkupInput(@NotNull UUID fileId, @NotNull @Positive Integer page,
            @NotNull @Size(min = 1, max = 20) List<@Valid @NotNull RfqMarkupAreaInput> areas) {
    }

    /** @param attachmentFileId an upload of the caller's own (the customer's RFQ file, staff's enquiry file) */
    record QueryMessageInput(@NotBlank @Size(max = 4000) String body, UUID attachmentFileId,
            @Valid RfqMarkupInput markup) {
    }

    /** A new thread on the RFQ, or on one part when partId is given. */
    record QueryInput(UUID partId, @NotBlank @Size(max = 200) String subject,
            @NotNull @Valid QueryMessageInput message) {
    }
}

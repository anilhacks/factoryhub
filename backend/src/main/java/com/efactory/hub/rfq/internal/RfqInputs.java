package com.efactory.hub.rfq.internal;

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
            @NotNull @Size(max = 30) List<@Valid RfqFileInput> files) {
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
}

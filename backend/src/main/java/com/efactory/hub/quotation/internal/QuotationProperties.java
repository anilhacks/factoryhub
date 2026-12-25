package com.efactory.hub.quotation.internal;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

/**
 * Vendor RFQ settings ({@code factoryhub.quotation}, D-48, D-50).
 *
 * @param reminderBefore how long before the due date vendors that have not quoted are reminded
 * @param bulkDownload   downloads by one vendor user within a window that alert vendor management
 * @param followUpEvery  when the next follow-up of a quotation is due after each contact with the client (D-56)
 */
@Validated
@ConfigurationProperties("factoryhub.quotation")
record QuotationProperties(@NotNull Duration reminderBefore, @Valid @NotNull BulkDownload bulkDownload,
        @NotNull Duration followUpEvery) {

    record BulkDownload(@Min(2) int count, @NotNull Duration within) {
    }
}

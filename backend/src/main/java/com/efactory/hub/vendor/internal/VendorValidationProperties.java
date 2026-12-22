package com.efactory.hub.vendor.internal;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;
import java.time.Period;

/**
 * Vendor validation settings ({@code factoryhub.vendor}, D-35, D-36).
 *
 * @param agreements validity, renewal notice, reminder interval for unsigned agreements, and when the
 *                   unsigned-agreements task escalates
 * @param pilot      how many live jobs a pilot vendor may hold
 */
@Validated
@ConfigurationProperties("factoryhub.vendor")
record VendorValidationProperties(@Valid @NotNull Agreements agreements, @Valid @NotNull Pilot pilot) {

    record Agreements(@NotNull Period validity, @NotNull Period renewalNotice, @NotNull Duration reminderEvery,
            @NotNull Duration escalateAfter) {
    }

    record Pilot(@Min(0) int maxLiveJobs) {
    }
}

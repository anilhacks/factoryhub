package com.efactory.hub.fieldaudit.internal;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Period;

/**
 * Field audit settings ({@code factoryhub.field-audit}, D-35, D-36).
 *
 * @param passMarkPercent    share of the maximum checklist score an audit needs to pass
 * @param capaDays           days a vendor has to close a CAPA before the re-audit
 * @param capaReminderBefore how long before the CAPA due date the vendor and Vendor Management are reminded
 * @param dueDateNotice      how long before a calibration or certificate falls due a task opens
 */
@Validated
@ConfigurationProperties("factoryhub.field-audit")
record FieldAuditProperties(@Min(1) @Max(100) int passMarkPercent, @Min(1) int capaDays,
        @NotNull Period capaReminderBefore, @NotNull Period dueDateNotice) {
}

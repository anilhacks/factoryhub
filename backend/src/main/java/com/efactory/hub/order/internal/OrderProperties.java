package com.efactory.hub.order.internal;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.math.BigDecimal;
import java.time.Duration;

/**
 * Order settings ({@code factoryhub.order}, D-58 to D-60).
 *
 * @param poTolerancePercent how far a PO value may be from the quotation total before Sales is warned
 * @param acceptWithin       when Operations must accept a confirmed order
 * @param acknowledgeWithin  when a vendor must acknowledge or query a PO
 */
@Validated
@ConfigurationProperties("factoryhub.order")
record OrderProperties(@NotNull @DecimalMin("0") BigDecimal poTolerancePercent, @NotNull Duration acceptWithin,
        @NotNull Duration acknowledgeWithin) {
}

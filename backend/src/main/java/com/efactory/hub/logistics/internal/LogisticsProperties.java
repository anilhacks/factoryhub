package com.efactory.hub.logistics.internal;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Logistics settings ({@code factoryhub.logistics}, D-70).
 *
 * @param inspectionBufferDays days added to a shipment's ETA for the quality inspection (FR-PS-18: 2 to 3)
 * @param hubPickupPoint       where CLIENT-scope deliveries go for the client to collect (FR-PS-19)
 */
@Validated
@ConfigurationProperties("factoryhub.logistics")
record LogisticsProperties(@Min(0) @Max(10) int inspectionBufferDays, @NotBlank String hubPickupPoint) {
}

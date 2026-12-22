package com.efactory.hub.customer.internal;

import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Period;

/**
 * Customer agreement settings ({@code factoryhub.customer.agreements}, D-31, D-32).
 *
 * @param validity      default validity offered when a signed copy is verified
 * @param renewalNotice how long before the end a renewal task opens and the RM is emailed
 */
@Validated
@ConfigurationProperties("factoryhub.customer.agreements")
record AgreementProperties(@NotNull Period validity, @NotNull Period renewalNotice) {
}

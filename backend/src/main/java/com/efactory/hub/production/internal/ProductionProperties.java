package com.efactory.hub.production.internal;

import com.efactory.hub.quality.HoldPoint;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.util.List;

/**
 * Production stages ({@code factoryhub.production}, D-61), in the order a vendor reaches them.
 *
 * @param stages the stages; fixed in configuration and shown under Settings → Production stages
 */
@Validated
@ConfigurationProperties("factoryhub.production")
record ProductionProperties(@NotEmpty List<@Valid Stage> stages) {

    ProductionProperties {
        stages = List.copyOf(stages);
        if (stages.stream().map(Stage::code).distinct().count() != stages.size()) {
            throw new IllegalArgumentException("factoryhub.production.stages: stage codes must be unique");
        }
    }

    /**
     * @param clientName       what the client sees for the stage (no vendor detail)
     * @param notifyOperations whether Operations is emailed when a vendor reaches the stage
     * @param holdPoint        the QAP hold point the stage reaches, or null (D-64)
     */
    record Stage(@NotBlank String code, @NotBlank String name, String clientName, boolean notifyOperations,
            HoldPoint holdPoint) {

        String shownToClient() {
            return clientName == null || clientName.isBlank() ? name : clientName;
        }
    }
}

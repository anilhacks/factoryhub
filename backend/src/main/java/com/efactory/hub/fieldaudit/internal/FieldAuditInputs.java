package com.efactory.hub.fieldaudit.internal;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Request bodies of the field audit endpoints. */
final class FieldAuditInputs {

    private FieldAuditInputs() {
    }

    /** Book a site visit or technical audit; which one follows from the vendor's status. */
    record ScheduleAuditInput(@NotNull Instant scheduledFor, @NotNull UUID auditorUserId,
            @Size(max = 2000) String agenda, Boolean confirmDoubleBooking) {
    }

    /** Does the address found on site agree with each record? Null leaves a check unanswered. */
    record LocationInput(Boolean matchesRegistration, Boolean matchesElectricityBill, Boolean matchesFactoryLicence,
            @Size(max = 2000) String note) {
    }

    record GpsInput(@NotNull @DecimalMin("-90") @DecimalMax("90") BigDecimal latitude,
            @NotNull @DecimalMin("-180") @DecimalMax("180") BigDecimal longitude,
            @DecimalMin("0") BigDecimal accuracyM, Instant capturedAt) {
    }

    record PhotoInput(@NotNull UUID fileId, @Size(max = 300) String caption,
            @DecimalMin("-90") @DecimalMax("90") BigDecimal latitude,
            @DecimalMin("-180") @DecimalMax("180") BigDecimal longitude, Instant takenAt) {
    }

    record ChecklistScoreInput(@NotNull UUID itemId, @Min(0) @Max(5) int score, @Size(max = 1000) String note,
            UUID photoFileId) {
    }

    record ChecklistScoresInput(@NotNull @Valid List<ChecklistScoreInput> scores) {
    }

    record MachineCheckInput(boolean present, @Size(max = 200) String precisionLimit,
            @Size(max = 20) String calibrationStatus, LocalDate calibrationDue, @Size(max = 1000) String note) {
    }

    record CertificateInput(@NotBlank String kind, @NotBlank @Size(max = 200) String name, @NotNull UUID fileId,
            LocalDate expiresOn) {
    }

    record MeasurementInput(@NotBlank @Size(max = 200) String characteristic, @NotNull BigDecimal nominal,
            @NotNull @DecimalMax("0") BigDecimal lowerTolerance, @NotNull @DecimalMin("0") BigDecimal upperTolerance,
            @NotNull BigDecimal measured) {
    }

    record SampleJobInput(@NotBlank String mode, @NotBlank @Size(max = 2000) String description,
            UUID drawingFileId, UUID faiFileId, @NotNull @Valid @Size(max = 100) List<MeasurementInput> measurements) {
    }

    /**
     * A decision on an audit: verify-location, flag-location or reject-location on a site visit;
     * approve-technical, request-capa or reject-vendor on a technical audit. For request-capa the reason
     * is the findings the vendor must correct.
     */
    record AuditDecisionInput(@NotBlank String action, @Size(max = 4000) String reason,
            @Size(max = 4000) String summary) {
    }

    record ValidationRejectInput(@NotBlank @Size(max = 2000) String reason) {
    }

    record ChecklistItemInput(@NotBlank @Size(max = 120) String name, @Size(max = 500) String description,
            Boolean active, @Min(0) int sortOrder) {
    }
}

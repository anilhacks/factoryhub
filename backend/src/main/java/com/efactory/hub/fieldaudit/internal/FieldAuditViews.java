package com.efactory.hub.fieldaudit.internal;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** What the field audit endpoints return. Names are unique across modules (springdoc schema names). */
final class FieldAuditViews {

    private FieldAuditViews() {
    }

    /** An audit in the calendar or on the vendor's page. */
    @Schema(requiredProperties = {"id", "vendorId", "vendorLabel", "vendorName", "kind", "status", "scheduledFor", "auditor"})
    record AuditSummaryView(UUID id, UUID vendorId, String vendorLabel, String vendorName, String vendorCity,
            String kind, String status, Instant scheduledFor, AuditorView auditor, String agenda, String outcome,
            Instant completedAt) {
    }

    @Schema(requiredProperties = {"userId", "name"})
    record AuditorView(UUID userId, String name) {
    }

    @Schema(requiredProperties = {"id", "fileName"})
    record AuditFileView(UUID id, String fileName) {
    }

    /** The vendor's declared factory, for checking it on site. */
    @Schema(requiredProperties = {"id", "label", "companyName", "status", "statusName"})
    record AuditVendorView(UUID id, String label, String companyName, String legalName, String factoryAddress,
            String factoryCity, String factoryState, String factoryPincode, String factoryLocation, String status,
            String statusName) {
    }

    record AuditLocationView(Boolean matchesRegistration, Boolean matchesElectricityBill,
            Boolean matchesFactoryLicence, String note, BigDecimal latitude, BigDecimal longitude,
            BigDecimal accuracyM, Instant capturedAt) {
    }

    @Schema(requiredProperties = {"id", "file", "takenAt"})
    record AuditPhotoView(UUID id, AuditFileView file, String caption, BigDecimal latitude, BigDecimal longitude,
            Instant takenAt) {
    }

    @Schema(requiredProperties = {"scored", "items", "total", "max", "percent", "passMarkPercent", "passed"})
    record ChecklistScoreView(int scored, int items, int total, int max, int percent, int passMarkPercent,
            boolean passed) {
    }

    @Schema(requiredProperties = {"itemId", "code", "name"})
    record ChecklistLineView(UUID itemId, String code, String name, String description, Integer score, String note,
            UUID photoFileId) {
    }

    /** A declared machine and, once checked, what the auditor found (FR-VO-09). */
    @Schema(requiredProperties = {"machineId", "machineType", "make", "quantity", "checked"})
    record MachineCheckView(UUID machineId, String machineType, String make, String model, int quantity,
            String declaredPrecision, String claimStatus, boolean checked, Boolean present, String precisionLimit,
            String calibrationStatus, LocalDate calibrationDue, String note) {
    }

    @Schema(requiredProperties = {"id", "kind", "name", "file"})
    record CertificateView(UUID id, String kind, String name, AuditFileView file, LocalDate expiresOn) {
    }

    @Schema(requiredProperties = {"characteristic", "nominal", "lowerTolerance", "upperTolerance", "measured", "withinTolerance"})
    record MeasurementView(String characteristic, BigDecimal nominal, BigDecimal lowerTolerance,
            BigDecimal upperTolerance, BigDecimal measured, boolean withinTolerance) {
    }

    @Schema(requiredProperties = {"mode", "description", "measurements", "allWithinTolerance"})
    record SampleJobView(String mode, String description, AuditFileView drawing, AuditFileView faiReport,
            List<MeasurementView> measurements, boolean allWithinTolerance) {
    }

    @Schema(requiredProperties = {"id", "auditId", "findings", "dueOn", "status"})
    record CapaView(UUID id, UUID auditId, String findings, LocalDate dueOn, String status) {
    }

    /**
     * A site visit or technical audit with everything recorded on it. {@code editable} is false once it is
     * decided; {@code missing} is what still blocks the positive decision; {@code actions} are the decisions
     * the signed-in user may take.
     */
    @Schema(requiredProperties = {"id", "kind", "status", "scheduledFor", "auditor", "vendor", "location", "photos", "score", "checklist", "scoresEditable", "machines", "certificates", "editable", "missing", "actions"})
    record AuditDetailView(UUID id, String kind, String status, Instant scheduledFor, AuditorView auditor,
            String agenda, AuditVendorView vendor, AuditLocationView location, List<AuditPhotoView> photos,
            ChecklistScoreView score, List<ChecklistLineView> checklist, boolean scoresEditable,
            List<MachineCheckView> machines, List<CertificateView> certificates, SampleJobView sampleJob,
            CapaView capa, String summary, String outcome, String outcomeReason, Instant completedAt,
            AuditFileView report, boolean editable, List<String> missing, List<String> actions) {
    }

    /**
     * The validation stage of a vendor: its audits, who may audit, what scheduling would create next, the
     * infrastructure result and pre-qualification, an open CAPA, and the actions the user may take.
     */
    @Schema(requiredProperties = {"vendorId", "status", "statusName", "audits", "auditors", "prequalificationMissing", "actions"})
    record VendorAuditsView(UUID vendorId, String status, String statusName, List<AuditSummaryView> audits,
            List<AuditorView> auditors, String nextAuditKind, ChecklistScoreView infrastructure,
            List<String> prequalificationMissing, AuditFileView prequalificationReport, CapaView openCapa,
            List<String> actions) {
    }

    /** A visit as the vendor sees it: when, what for and the agenda; never who else is audited. */
    @Schema(requiredProperties = {"id", "kind", "scheduledFor"})
    record MyVisitView(UUID id, String kind, Instant scheduledFor, String agenda) {
    }

    @Schema(requiredProperties = {"visits"})
    record MyVisitsView(List<MyVisitView> visits, CapaView capa) {
    }

    @Schema(requiredProperties = {"id", "kind", "code", "name", "active", "sortOrder"})
    record ChecklistItemView(UUID id, String kind, String code, String name, String description, boolean active,
            int sortOrder) {
    }
}

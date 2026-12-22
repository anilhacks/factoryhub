package com.efactory.hub.fieldaudit.internal;

import com.efactory.hub.shared.persistence.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * A site visit (FR-VO-04 to FR-VO-08) or technical audit (FR-VO-09 to FR-VO-12) of a vendor, by one auditor on
 * one date. Its scores, photos, machine checks, certificates and sample job are separate rows.
 */
@Entity
@Table(name = "audit", schema = "field_audit")
class Audit extends AuditedEntity {

    enum Kind { SITE, TECHNICAL }

    enum Status { SCHEDULED, COMPLETED, CANCELLED }

    enum Outcome { VERIFIED, FLAGGED, REJECTED, APPROVED, CAPA }

    @Column(nullable = false, updatable = false)
    private UUID vendorId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private Kind kind;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status;

    @Column(nullable = false)
    private Instant scheduledFor;

    @Column(nullable = false)
    private UUID auditorUserId;

    private String agenda;
    private Boolean addressMatchesRegistration;
    private Boolean addressMatchesElectricityBill;
    private Boolean addressMatchesFactoryLicence;
    private String locationNote;
    private BigDecimal gpsLatitude;
    private BigDecimal gpsLongitude;
    @Column(name = "gps_accuracy_m")
    private BigDecimal gpsAccuracyM;
    private Instant gpsCapturedAt;
    private String summary;

    @Enumerated(EnumType.STRING)
    private Outcome outcome;

    private String outcomeReason;
    private Instant completedAt;
    private UUID completedBy;
    private UUID reportFileId;

    protected Audit() {
    }

    Audit(UUID vendorId, Kind kind, Instant scheduledFor, UUID auditorUserId, String agenda) {
        this.vendorId = vendorId;
        this.kind = kind;
        this.status = Status.SCHEDULED;
        this.scheduledFor = scheduledFor;
        this.auditorUserId = auditorUserId;
        this.agenda = agenda;
    }

    void location(Boolean registration, Boolean electricityBill, Boolean factoryLicence, String note) {
        this.addressMatchesRegistration = registration;
        this.addressMatchesElectricityBill = electricityBill;
        this.addressMatchesFactoryLicence = factoryLicence;
        this.locationNote = note;
    }

    void gps(BigDecimal latitude, BigDecimal longitude, BigDecimal accuracyM, Instant capturedAt) {
        this.gpsLatitude = latitude;
        this.gpsLongitude = longitude;
        this.gpsAccuracyM = accuracyM;
        this.gpsCapturedAt = capturedAt;
    }

    void summary(String summary) {
        this.summary = summary;
    }

    void complete(Outcome outcome, String reason, UUID by, Instant at) {
        this.status = Status.COMPLETED;
        this.outcome = outcome;
        this.outcomeReason = reason;
        this.completedBy = by;
        this.completedAt = at;
    }

    void cancel(String reason, UUID by, Instant at) {
        this.status = Status.CANCELLED;
        this.outcomeReason = reason;
        this.completedBy = by;
        this.completedAt = at;
    }

    void report(UUID fileId) {
        this.reportFileId = fileId;
    }

    boolean locationAnswered() {
        return addressMatchesRegistration != null && addressMatchesElectricityBill != null
                && addressMatchesFactoryLicence != null;
    }

    boolean hasGps() {
        return gpsLatitude != null && gpsLongitude != null;
    }

    Map<String, Object> auditView() {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("kind", kind);
        view.put("status", status);
        view.put("scheduledFor", scheduledFor);
        view.put("auditorUserId", auditorUserId);
        view.put("agenda", agenda);
        view.put("addressMatchesRegistration", addressMatchesRegistration);
        view.put("addressMatchesElectricityBill", addressMatchesElectricityBill);
        view.put("addressMatchesFactoryLicence", addressMatchesFactoryLicence);
        view.put("locationNote", locationNote);
        view.put("gpsLatitude", gpsLatitude);
        view.put("gpsLongitude", gpsLongitude);
        view.put("gpsAccuracyM", gpsAccuracyM);
        view.put("summary", summary);
        view.put("outcome", outcome);
        view.put("outcomeReason", outcomeReason);
        view.put("reportFileId", reportFileId);
        return view;
    }

    UUID getVendorId() {
        return vendorId;
    }

    Kind getKind() {
        return kind;
    }

    Status getStatus() {
        return status;
    }

    Instant getScheduledFor() {
        return scheduledFor;
    }

    UUID getAuditorUserId() {
        return auditorUserId;
    }

    String getAgenda() {
        return agenda;
    }

    Boolean getAddressMatchesRegistration() {
        return addressMatchesRegistration;
    }

    Boolean getAddressMatchesElectricityBill() {
        return addressMatchesElectricityBill;
    }

    Boolean getAddressMatchesFactoryLicence() {
        return addressMatchesFactoryLicence;
    }

    String getLocationNote() {
        return locationNote;
    }

    BigDecimal getGpsLatitude() {
        return gpsLatitude;
    }

    BigDecimal getGpsLongitude() {
        return gpsLongitude;
    }

    BigDecimal getGpsAccuracyM() {
        return gpsAccuracyM;
    }

    Instant getGpsCapturedAt() {
        return gpsCapturedAt;
    }

    String getSummary() {
        return summary;
    }

    Outcome getOutcome() {
        return outcome;
    }

    String getOutcomeReason() {
        return outcomeReason;
    }

    Instant getCompletedAt() {
        return completedAt;
    }

    UUID getReportFileId() {
        return reportFileId;
    }
}

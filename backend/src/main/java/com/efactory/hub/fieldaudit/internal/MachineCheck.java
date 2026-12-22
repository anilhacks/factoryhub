package com.efactory.hub.fieldaudit.internal;

import com.efactory.hub.shared.persistence.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** A declared machine as the technical auditor found it: present, precision, calibration (FR-VO-09). */
@Entity
@Table(name = "machine_check", schema = "field_audit")
class MachineCheck extends AuditedEntity {

    @Column(nullable = false, updatable = false)
    private UUID auditId;

    @Column(nullable = false, updatable = false)
    private UUID machineId;

    @Column(nullable = false)
    private String machineType;

    @Column(nullable = false)
    private String make;

    private String model;
    private boolean present;
    private String precisionLimit;
    private String calibrationStatus;
    private LocalDate calibrationDue;
    private String note;
    private Instant dueRemindedAt;

    protected MachineCheck() {
    }

    MachineCheck(UUID auditId, UUID machineId, String machineType, String make, String model) {
        this.auditId = auditId;
        this.machineId = machineId;
        this.machineType = machineType;
        this.make = make;
        this.model = model;
    }

    void update(boolean present, String precisionLimit, String calibrationStatus, LocalDate calibrationDue,
            String note) {
        this.present = present;
        this.precisionLimit = precisionLimit;
        this.calibrationStatus = calibrationStatus;
        if (calibrationDue == null || !calibrationDue.equals(this.calibrationDue)) {
            this.dueRemindedAt = null;
        }
        this.calibrationDue = calibrationDue;
        this.note = note;
    }

    void reminded(Instant at) {
        this.dueRemindedAt = at;
    }

    Map<String, Object> auditView() {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("machineId", machineId);
        view.put("present", present);
        view.put("precisionLimit", precisionLimit);
        view.put("calibrationStatus", calibrationStatus);
        view.put("calibrationDue", calibrationDue);
        view.put("note", note);
        return view;
    }

    UUID getAuditId() {
        return auditId;
    }

    UUID getMachineId() {
        return machineId;
    }

    String getMachineType() {
        return machineType;
    }

    String getMake() {
        return make;
    }

    String getModel() {
        return model;
    }

    boolean isPresent() {
        return present;
    }

    String getPrecisionLimit() {
        return precisionLimit;
    }

    String getCalibrationStatus() {
        return calibrationStatus;
    }

    LocalDate getCalibrationDue() {
        return calibrationDue;
    }

    String getNote() {
        return note;
    }
}

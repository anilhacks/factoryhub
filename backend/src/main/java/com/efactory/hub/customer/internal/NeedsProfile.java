package com.efactory.hub.customer.internal;

import com.efactory.hub.shared.persistence.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** What a customer makes, as structured data for routing RFQs and matching vendors (FR-CO-04, ST-07.1). */
@Entity
@Table(name = "needs_profile", schema = "customer")
class NeedsProfile extends AuditedEntity {

    /** Processes from FR-CO-04. */
    enum Process {
        CNC, VMC, TURNING, HEAVY_FABRICATION, CUTTING, TOOLING, OTHER
    }

    @Column(nullable = false, updatable = false)
    private UUID customerId;

    /** Process codes, comma separated. */
    @Column(nullable = false)
    private String processes;

    private String otherProcess;
    private String materials;
    private String monthlyVolume;
    private String batchSize;
    private String tolerances;
    private String notes;

    protected NeedsProfile() {
    }

    NeedsProfile(UUID customerId) {
        this.customerId = customerId;
        this.processes = "";
    }

    void update(List<Process> processes, String otherProcess, String materials, String monthlyVolume,
            String batchSize, String tolerances, String notes) {
        this.processes = String.join(",", processes.stream().distinct().map(Process::name).toList());
        this.otherProcess = processes.contains(Process.OTHER) ? otherProcess : null;
        this.materials = materials;
        this.monthlyVolume = monthlyVolume;
        this.batchSize = batchSize;
        this.tolerances = tolerances;
        this.notes = notes;
    }

    List<Process> processList() {
        return processes.isBlank() ? List.of()
                : Arrays.stream(processes.split(",")).map(Process::valueOf).toList();
    }

    Map<String, Object> auditView() {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("processes", processes);
        view.put("otherProcess", otherProcess);
        view.put("materials", materials);
        view.put("monthlyVolume", monthlyVolume);
        view.put("batchSize", batchSize);
        view.put("tolerances", tolerances);
        view.put("notes", notes);
        return view;
    }

    UUID getCustomerId() {
        return customerId;
    }

    String getOtherProcess() {
        return otherProcess;
    }

    String getMaterials() {
        return materials;
    }

    String getMonthlyVolume() {
        return monthlyVolume;
    }

    String getBatchSize() {
        return batchSize;
    }

    String getTolerances() {
        return tolerances;
    }

    String getNotes() {
        return notes;
    }
}

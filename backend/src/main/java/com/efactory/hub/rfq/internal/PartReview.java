package com.efactory.hub.rfq.internal;

import com.efactory.hub.shared.persistence.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** The engineer's review of a part (ST-16.1): seen by factoryHub staff only. */
@Entity
@Table(name = "part_review", schema = "rfq")
class PartReview extends AuditedEntity {

    enum Feasibility { FEASIBLE, FEASIBLE_WITH_CHANGES, NOT_FEASIBLE }

    @Column(nullable = false, updatable = false)
    private UUID partId;

    @Column(nullable = false)
    private int revision;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Feasibility feasibility;

    private String dfmNotes;

    @Column(nullable = false)
    private String requiredSkills = "";

    private String vendorDescription;

    protected PartReview() {
    }

    PartReview(UUID partId) {
        this.partId = partId;
    }

    void record(int revision, Feasibility feasibility, String dfmNotes, List<String> requiredSkills,
            String vendorDescription) {
        this.revision = revision;
        this.feasibility = feasibility;
        this.dfmNotes = dfmNotes;
        this.requiredSkills = String.join(",", requiredSkills);
        this.vendorDescription = vendorDescription;
    }

    Map<String, Object> auditView() {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("partId", partId);
        view.put("revision", revision);
        view.put("feasibility", feasibility);
        view.put("dfmNotes", dfmNotes);
        view.put("requiredSkills", requiredSkills);
        view.put("vendorDescription", vendorDescription);
        return view;
    }

    UUID getPartId() {
        return partId;
    }

    int getRevision() {
        return revision;
    }

    Feasibility getFeasibility() {
        return feasibility;
    }

    String getDfmNotes() {
        return dfmNotes;
    }

    List<String> requiredSkills() {
        return requiredSkills.isBlank() ? List.of() : Arrays.asList(requiredSkills.split(","));
    }

    String getVendorDescription() {
        return vendorDescription;
    }
}

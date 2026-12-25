package com.efactory.hub.rfq.internal;

import com.efactory.hub.shared.persistence.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** One revision of a part (ST-14.4): what is to be made, and the files that show it. */
@Entity
@Table(name = "part_revision", schema = "rfq")
class PartRevision extends AuditedEntity {

    @Column(nullable = false, updatable = false)
    private UUID partId;

    @Column(nullable = false, updatable = false)
    private int revision;

    @Column(nullable = false)
    private String name;

    private String customerPartNumber;
    private String material;
    private Integer quantity;
    private String tolerance;
    private String notes;
    private String changeNote;

    /** The configured selections (D-67) as JSON: a list of PartSelections.Stored. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false)
    private String selections = "[]";

    protected PartRevision() {
    }

    PartRevision(UUID partId, int revision, String changeNote) {
        this.partId = partId;
        this.revision = revision;
        this.changeNote = changeNote;
        this.name = "";
    }

    void data(String name, String customerPartNumber, String material, Integer quantity, String tolerance,
            String notes) {
        this.name = name;
        this.customerPartNumber = customerPartNumber;
        this.material = material;
        this.quantity = quantity;
        this.tolerance = tolerance;
        this.notes = notes;
    }

    void selections(String selections) {
        this.selections = selections;
    }

    String getSelections() {
        return selections;
    }

    Map<String, Object> auditView() {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("partId", partId);
        view.put("revision", revision);
        view.put("name", name);
        view.put("customerPartNumber", customerPartNumber);
        view.put("material", material);
        view.put("quantity", quantity);
        view.put("tolerance", tolerance);
        view.put("notes", notes);
        view.put("changeNote", changeNote);
        view.put("selections", selections);
        return view;
    }

    UUID getPartId() {
        return partId;
    }

    int getRevision() {
        return revision;
    }

    String getName() {
        return name;
    }

    String getCustomerPartNumber() {
        return customerPartNumber;
    }

    String getMaterial() {
        return material;
    }

    Integer getQuantity() {
        return quantity;
    }

    String getTolerance() {
        return tolerance;
    }

    String getNotes() {
        return notes;
    }

    String getChangeNote() {
        return changeNote;
    }
}

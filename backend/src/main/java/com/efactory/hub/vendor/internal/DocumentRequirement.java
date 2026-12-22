package com.efactory.hub.vendor.internal;

import com.efactory.hub.shared.persistence.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** A document the vendor application asks for (FR-VO-02), maintained by back office admins. */
@Entity
@Table(name = "document_requirement", schema = "vendor")
public class DocumentRequirement extends AuditedEntity {

    @Column(nullable = false, updatable = false)
    private String code;

    @Column(nullable = false)
    private String name;

    private String description;
    private boolean mandatory;
    private boolean active;
    private int sortOrder;

    protected DocumentRequirement() {
    }

    public DocumentRequirement(String code, String name, String description, boolean mandatory, int sortOrder) {
        this.code = code;
        this.name = name;
        this.description = description;
        this.mandatory = mandatory;
        this.active = true;
        this.sortOrder = sortOrder;
    }

    public void update(String name, String description, boolean mandatory, boolean active, int sortOrder) {
        this.name = name;
        this.description = description;
        this.mandatory = mandatory;
        this.active = active;
        this.sortOrder = sortOrder;
    }

    public String getCode() {
        return code;
    }

    public String getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }

    public boolean isMandatory() {
        return mandatory;
    }

    public boolean isActive() {
        return active;
    }

    public int getSortOrder() {
        return sortOrder;
    }
}

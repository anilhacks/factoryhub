package com.efactory.hub.customer.internal;

import com.efactory.hub.shared.persistence.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** One item of the KYC checklist (D-24), maintained by back office admins. */
@Entity
@Table(name = "kyc_requirement", schema = "customer")
public class KycRequirement extends AuditedEntity {

    @Column(nullable = false, updatable = false)
    private String code;

    @Column(nullable = false)
    private String name;

    private String description;
    private boolean mandatory;
    private boolean active;
    private int sortOrder;

    protected KycRequirement() {
    }

    public KycRequirement(String code, String name, String description, boolean mandatory, int sortOrder) {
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

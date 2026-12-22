package com.efactory.hub.vendor.internal;

import com.efactory.hub.shared.persistence.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.MappedSuperclass;

/** A named entry of a list back office admins maintain: skill tags and machining tiers (D-26). */
@MappedSuperclass
public abstract class MasterEntry extends AuditedEntity {

    @Column(nullable = false, updatable = false)
    private String code;

    @Column(nullable = false)
    private String name;

    private boolean active;
    private int sortOrder;

    protected MasterEntry() {
    }

    protected MasterEntry(String code, String name, int sortOrder) {
        this.code = code;
        this.name = name;
        this.active = true;
        this.sortOrder = sortOrder;
    }

    public void update(String name, boolean active, int sortOrder) {
        this.name = name;
        this.active = active;
        this.sortOrder = sortOrder;
    }

    public String getCode() {
        return code;
    }

    public String getName() {
        return name;
    }

    public boolean isActive() {
        return active;
    }

    public int getSortOrder() {
        return sortOrder;
    }
}

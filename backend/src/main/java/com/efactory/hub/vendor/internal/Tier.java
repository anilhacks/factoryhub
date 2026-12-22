package com.efactory.hub.vendor.internal;

import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** A machining tier (FR-VO-03, configurable). None are preset until O-09 is decided. */
@Entity
@Table(name = "tier", schema = "vendor")
public class Tier extends MasterEntry {

    private String description;

    protected Tier() {
    }

    public Tier(String code, String name, String description, int sortOrder) {
        super(code, name, sortOrder);
        this.description = description;
    }

    public void describe(String description) {
        this.description = description;
    }

    public String getDescription() {
        return description;
    }
}

package com.efactory.hub.quotation.internal;

import com.efactory.hub.shared.persistence.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.util.LinkedHashMap;
import java.util.Map;

/** A reason an enquiry is lost, from the list admins maintain (ST-18.5, D-56). */
@Entity
@Table(name = "lost_reason", schema = "quote")
class LostReason extends AuditedEntity {

    @Column(nullable = false, updatable = false)
    private String code;

    @Column(nullable = false)
    private String name;

    private boolean active;
    private int sortOrder;

    protected LostReason() {
    }

    LostReason(String code, String name, int sortOrder) {
        this.code = code;
        this.name = name;
        this.active = true;
        this.sortOrder = sortOrder;
    }

    void update(String name, boolean active, int sortOrder) {
        this.name = name;
        this.active = active;
        this.sortOrder = sortOrder;
    }

    Map<String, Object> auditView() {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("code", code);
        view.put("name", name);
        view.put("active", active);
        view.put("sortOrder", sortOrder);
        return view;
    }

    String getCode() {
        return code;
    }

    String getName() {
        return name;
    }

    boolean isActive() {
        return active;
    }

    int getSortOrder() {
        return sortOrder;
    }
}

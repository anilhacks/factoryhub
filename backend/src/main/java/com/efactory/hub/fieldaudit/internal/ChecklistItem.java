package com.efactory.hub.fieldaudit.internal;

import com.efactory.hub.shared.persistence.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import java.util.LinkedHashMap;
import java.util.Map;

/** An infrastructure or QMS checklist item admins maintain (D-35); each audit scores it 0 to 5. */
@Entity
@Table(name = "checklist_item", schema = "field_audit")
class ChecklistItem extends AuditedEntity {

    enum Kind { INFRASTRUCTURE, QMS }

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private Kind kind;

    @Column(nullable = false, updatable = false)
    private String code;

    @Column(nullable = false)
    private String name;

    private String description;
    private boolean active;
    private int sortOrder;

    protected ChecklistItem() {
    }

    ChecklistItem(Kind kind, String code, String name, String description, int sortOrder) {
        this.kind = kind;
        this.code = code;
        this.active = true;
        update(name, description, true, sortOrder);
    }

    void update(String name, String description, boolean active, int sortOrder) {
        this.name = name;
        this.description = description;
        this.active = active;
        this.sortOrder = sortOrder;
    }

    Map<String, Object> auditView() {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("kind", kind);
        view.put("code", code);
        view.put("name", name);
        view.put("description", description);
        view.put("active", active);
        view.put("sortOrder", sortOrder);
        return view;
    }

    Kind getKind() {
        return kind;
    }

    String getCode() {
        return code;
    }

    String getName() {
        return name;
    }

    String getDescription() {
        return description;
    }

    boolean isActive() {
        return active;
    }

    int getSortOrder() {
        return sortOrder;
    }
}

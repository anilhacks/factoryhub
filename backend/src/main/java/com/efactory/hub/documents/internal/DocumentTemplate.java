package com.efactory.hub.documents.internal;

import com.efactory.hub.shared.persistence.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.util.Arrays;
import java.util.List;

/** A document template (docs.document_template); its text lives in numbered versions. */
@Entity
@Table(name = "document_template", schema = "docs")
class DocumentTemplate extends AuditedEntity {

    @Column(nullable = false, updatable = false)
    private String code;

    @Column(nullable = false)
    private String name;

    private String description;

    /** The merge fields this kind of template may use, comma separated. */
    @Column(nullable = false)
    private String mergeFields;

    @Column(nullable = false)
    private int currentVersion;

    protected DocumentTemplate() {
    }

    List<String> mergeFieldList() {
        return Arrays.stream(mergeFields.split(",")).map(String::trim).filter(field -> !field.isEmpty()).toList();
    }

    int nextVersion() {
        currentVersion += 1;
        return currentVersion;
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

    int getCurrentVersion() {
        return currentVersion;
    }
}

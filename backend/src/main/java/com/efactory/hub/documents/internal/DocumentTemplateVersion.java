package com.efactory.hub.documents.internal;

import com.efactory.hub.shared.persistence.AssignedIdEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** One saved text of a template (docs.document_template_version); never changed once saved. */
@Entity
@Table(name = "document_template_version", schema = "docs")
class DocumentTemplateVersion extends AssignedIdEntity {

    @Column(nullable = false, updatable = false)
    private UUID templateId;

    @Column(name = "version", nullable = false, updatable = false)
    private int number;

    @Column(nullable = false, updatable = false)
    private String body;

    @Column(updatable = false)
    private String changeNote;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @Column(updatable = false)
    private UUID createdBy;

    protected DocumentTemplateVersion() {
    }

    DocumentTemplateVersion(UUID templateId, int number, String body, String changeNote, Instant createdAt,
            UUID createdBy) {
        this.templateId = templateId;
        this.number = number;
        this.body = body;
        this.changeNote = changeNote;
        this.createdAt = createdAt;
        this.createdBy = createdBy;
    }

    int getNumber() {
        return number;
    }

    String getBody() {
        return body;
    }

    String getChangeNote() {
        return changeNote;
    }

    Instant getCreatedAt() {
        return createdAt;
    }

    UUID getCreatedBy() {
        return createdBy;
    }
}

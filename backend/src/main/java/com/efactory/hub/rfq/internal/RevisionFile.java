package com.efactory.hub.rfq.internal;

import com.efactory.hub.shared.persistence.AssignedIdEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** A file on a part revision (FR-CO-10). The same file may sit on several revisions when it did not change. */
@Entity
@Table(name = "revision_file", schema = "rfq")
class RevisionFile extends AssignedIdEntity {

    enum Kind { DRAWING_2D, MODEL_3D, BOM, TOLERANCE_SPEC, OTHER }

    @Column(nullable = false, updatable = false)
    private UUID revisionId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private Kind kind;

    @Column(nullable = false, updatable = false)
    private UUID fileId;

    @Column(nullable = false, updatable = false)
    private Instant addedAt;

    @Column(updatable = false)
    private UUID addedBy;

    protected RevisionFile() {
    }

    RevisionFile(UUID revisionId, Kind kind, UUID fileId, Instant addedAt, UUID addedBy) {
        this.revisionId = revisionId;
        this.kind = kind;
        this.fileId = fileId;
        this.addedAt = addedAt;
        this.addedBy = addedBy;
    }

    UUID getRevisionId() {
        return revisionId;
    }

    Kind getKind() {
        return kind;
    }

    UUID getFileId() {
        return fileId;
    }
}

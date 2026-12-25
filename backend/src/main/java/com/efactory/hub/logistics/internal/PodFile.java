package com.efactory.hub.logistics.internal;

import com.efactory.hub.shared.persistence.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import java.util.UUID;

/** A proof of delivery file: signature, photo, GRN scan (ST-24.5). */
@Entity
@Table(name = "pod_file", schema = "logistics")
class PodFile extends AuditedEntity {

    enum Kind { SIGNATURE, PHOTO, GRN, OTHER }

    @Column(nullable = false, updatable = false)
    private UUID shipmentId;

    @Column(nullable = false, updatable = false)
    private UUID customerId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private Kind kind;

    @Column(nullable = false, updatable = false)
    private UUID fileId;

    protected PodFile() {
    }

    PodFile(UUID shipmentId, UUID customerId, Kind kind, UUID fileId) {
        this.shipmentId = shipmentId;
        this.customerId = customerId;
        this.kind = kind;
        this.fileId = fileId;
    }

    Kind getKind() { return kind; }
    UUID getFileId() { return fileId; }
}

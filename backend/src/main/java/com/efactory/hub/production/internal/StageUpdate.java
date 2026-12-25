package com.efactory.hub.production.internal;

import com.efactory.hub.shared.persistence.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import java.util.UUID;

/** A vendor reaching a stage, or Operations correcting the stage with a reason (ST-21.1). */
@Entity
@Table(name = "stage_update", schema = "prod")
class StageUpdate extends AuditedEntity {

    enum Kind { VENDOR, CORRECTION }

    @Column(nullable = false, updatable = false)
    private UUID vendorPoId;
    @Column(nullable = false, updatable = false)
    private UUID orderId;
    @Column(nullable = false, updatable = false)
    private String stageCode;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private Kind kind;
    private String note;
    private UUID photoFileId;

    protected StageUpdate() {
    }

    StageUpdate(UUID vendorPoId, UUID orderId, String stageCode, Kind kind, String note, UUID photoFileId) {
        this.vendorPoId = vendorPoId;
        this.orderId = orderId;
        this.stageCode = stageCode;
        this.kind = kind;
        this.note = note;
        this.photoFileId = photoFileId;
    }

    UUID getVendorPoId() { return vendorPoId; }
    UUID getOrderId() { return orderId; }
    String getStageCode() { return stageCode; }
    Kind getKind() { return kind; }
    String getNote() { return note; }
    UUID getPhotoFileId() { return photoFileId; }
}

package com.efactory.hub.quality.internal;

import com.efactory.hub.shared.persistence.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.util.UUID;

/** A photo or measurement report of an inspection (INSPECTION_EVIDENCE; staff only). */
@Entity
@Table(name = "inspection_file", schema = "quality")
class InspectionFile extends AuditedEntity {

    @Column(nullable = false, updatable = false)
    private UUID inspectionId;
    @Column(nullable = false, updatable = false)
    private UUID orderId;
    @Column(nullable = false, updatable = false)
    private UUID vendorPoId;
    @Column(nullable = false, updatable = false)
    private UUID fileId;

    protected InspectionFile() {
    }

    InspectionFile(Inspection inspection, UUID fileId) {
        this.inspectionId = inspection.getId();
        this.orderId = inspection.getOrderId();
        this.vendorPoId = inspection.getVendorPoId();
        this.fileId = fileId;
    }

    UUID getInspectionId() { return inspectionId; }
    UUID getFileId() { return fileId; }
}

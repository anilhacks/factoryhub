package com.efactory.hub.quality.internal;

import com.efactory.hub.shared.persistence.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** The result for one CTQ parameter, with its limits copied from the QAP (ST-22.4). */
@Entity
@Table(name = "inspection_measurement", schema = "quality")
class InspectionMeasurement extends AuditedEntity {

    @Column(nullable = false, updatable = false)
    private UUID inspectionId;
    @Column(nullable = false, updatable = false)
    private UUID orderId;
    @Column(nullable = false, updatable = false)
    private UUID vendorPoId;
    @Column(nullable = false, updatable = false)
    private UUID ctqParameterId;
    @Column(nullable = false, updatable = false)
    private int position;
    @Column(nullable = false, updatable = false)
    private String name;
    private String specification;
    private BigDecimal lowerLimit;
    private BigDecimal upperLimit;
    private String unit;
    private BigDecimal measuredValue;
    @Column(nullable = false)
    private boolean conforming;
    private String note;

    protected InspectionMeasurement() {
    }

    InspectionMeasurement(Inspection inspection, CtqParameter ctq, BigDecimal measuredValue, boolean conforming,
            String note) {
        this.inspectionId = inspection.getId();
        this.orderId = inspection.getOrderId();
        this.vendorPoId = inspection.getVendorPoId();
        this.ctqParameterId = ctq.getId();
        this.position = ctq.getPosition();
        this.name = ctq.getName();
        this.specification = ctq.getSpecification();
        this.lowerLimit = ctq.getLowerLimit();
        this.upperLimit = ctq.getUpperLimit();
        this.unit = ctq.getUnit();
        this.measuredValue = measuredValue;
        this.conforming = conforming;
        this.note = note;
    }

    Map<String, Object> auditView() {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("name", name);
        view.put("measuredValue", measuredValue);
        view.put("conforming", conforming);
        view.put("note", note);
        return view;
    }

    UUID getInspectionId() { return inspectionId; }
    int getPosition() { return position; }
    String getName() { return name; }
    String getSpecification() { return specification; }
    BigDecimal getLowerLimit() { return lowerLimit; }
    BigDecimal getUpperLimit() { return upperLimit; }
    String getUnit() { return unit; }
    BigDecimal getMeasuredValue() { return measuredValue; }
    boolean isConforming() { return conforming; }
    String getNote() { return note; }
}

package com.efactory.hub.quality.internal;

import com.efactory.hub.quality.HoldPoint;
import com.efactory.hub.shared.persistence.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * A CTQ parameter, checked at one hold point (ST-22.1). With a lower and/or upper limit the measured value decides
 * conformity; without, the inspector judges it.
 */
@Entity
@Table(name = "ctq_parameter", schema = "quality")
class CtqParameter extends AuditedEntity {

    @Column(nullable = false, updatable = false)
    private UUID qapId;
    @Column(nullable = false, updatable = false)
    private UUID orderId;
    @Column(nullable = false)
    private int position;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private HoldPoint holdPoint;
    @Column(nullable = false)
    private String name;
    private String specification;
    private BigDecimal lowerLimit;
    private BigDecimal upperLimit;
    private String unit;
    private String method;

    protected CtqParameter() {
    }

    CtqParameter(UUID qapId, UUID orderId, int position, HoldPoint holdPoint, String name, String specification,
            BigDecimal lowerLimit, BigDecimal upperLimit, String unit, String method) {
        this.qapId = qapId;
        this.orderId = orderId;
        this.position = position;
        this.holdPoint = holdPoint;
        this.name = name;
        this.specification = specification;
        this.lowerLimit = lowerLimit;
        this.upperLimit = upperLimit;
        this.unit = unit;
        this.method = method;
    }

    boolean measured() {
        return lowerLimit != null || upperLimit != null;
    }

    boolean within(BigDecimal value) {
        return (lowerLimit == null || value.compareTo(lowerLimit) >= 0)
                && (upperLimit == null || value.compareTo(upperLimit) <= 0);
    }

    UUID getQapId() { return qapId; }
    int getPosition() { return position; }
    HoldPoint getHoldPoint() { return holdPoint; }
    String getName() { return name; }
    String getSpecification() { return specification; }
    BigDecimal getLowerLimit() { return lowerLimit; }
    BigDecimal getUpperLimit() { return upperLimit; }
    String getUnit() { return unit; }
    String getMethod() { return method; }
}

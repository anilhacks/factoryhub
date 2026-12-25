package com.efactory.hub.quotation.internal;

import com.efactory.hub.shared.persistence.AssignedIdEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** One part of a vendor quote: price per unit in INR excluding GST and lead time in days (D-49). */
@Entity
@Table(name = "vendor_quote_line", schema = "quote")
class VendorQuoteLine extends AssignedIdEntity {

    enum Feasibility { CAN_MAKE, CAN_MAKE_WITH_CHANGES, CANNOT_MAKE }

    @Column(nullable = false, updatable = false)
    private UUID quoteId;

    @Column(nullable = false, updatable = false)
    private UUID partId;

    @Column(nullable = false, updatable = false)
    private int partRevision;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private Feasibility feasibility;

    @Column(updatable = false)
    private BigDecimal unitPrice;

    @Column(updatable = false)
    private Integer leadTimeDays;

    @Column(updatable = false)
    private String remarks;

    protected VendorQuoteLine() {
    }

    VendorQuoteLine(UUID quoteId, UUID partId, int partRevision, Feasibility feasibility, BigDecimal unitPrice,
            Integer leadTimeDays, String remarks) {
        this.quoteId = quoteId;
        this.partId = partId;
        this.partRevision = partRevision;
        this.feasibility = feasibility;
        this.unitPrice = unitPrice;
        this.leadTimeDays = leadTimeDays;
        this.remarks = remarks;
    }

    Map<String, Object> auditView() {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("partId", partId);
        view.put("partRevision", partRevision);
        view.put("feasibility", feasibility);
        view.put("unitPrice", unitPrice);
        view.put("leadTimeDays", leadTimeDays);
        view.put("remarks", remarks);
        return view;
    }

    UUID getQuoteId() {
        return quoteId;
    }

    UUID getPartId() {
        return partId;
    }

    int getPartRevision() {
        return partRevision;
    }

    Feasibility getFeasibility() {
        return feasibility;
    }

    BigDecimal getUnitPrice() {
        return unitPrice;
    }

    Integer getLeadTimeDays() {
        return leadTimeDays;
    }

    String getRemarks() {
        return remarks;
    }
}

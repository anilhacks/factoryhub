package com.efactory.hub.order.internal;

import com.efactory.hub.shared.persistence.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** A locked order line (ST-19.2): the quotation's price for one part revision, and the vendor chosen for it. */
@Entity
@Table(name = "order_line", schema = "orders")
class OrderLine extends AuditedEntity {

    @Column(nullable = false, updatable = false)
    private UUID orderId;
    private int position;
    private UUID partId;
    private String partLabel;
    private int partRevision;
    private String description;
    private int quantity;
    private BigDecimal unitPrice;
    private BigDecimal gstPercent;
    private int leadTimeDays;
    private UUID vendorId;
    private BigDecimal vendorUnitCost;
    private int vendorLeadTimeDays;

    protected OrderLine() {
    }

    OrderLine(UUID orderId, int position, UUID partId, String partLabel, int partRevision, String description,
            int quantity, BigDecimal unitPrice, BigDecimal gstPercent, int leadTimeDays, UUID vendorId,
            BigDecimal vendorUnitCost, int vendorLeadTimeDays) {
        this.orderId = orderId;
        this.position = position;
        this.partId = partId;
        this.partLabel = partLabel;
        this.partRevision = partRevision;
        this.description = description;
        this.quantity = quantity;
        this.unitPrice = unitPrice;
        this.gstPercent = gstPercent;
        this.leadTimeDays = leadTimeDays;
        this.vendorId = vendorId;
        this.vendorUnitCost = vendorUnitCost;
        this.vendorLeadTimeDays = vendorLeadTimeDays;
    }

    BigDecimal amount() {
        return unitPrice.multiply(BigDecimal.valueOf(quantity)).setScale(2, RoundingMode.HALF_UP);
    }

    BigDecimal vendorAmount() {
        return vendorUnitCost.multiply(BigDecimal.valueOf(quantity)).setScale(2, RoundingMode.HALF_UP);
    }

    Map<String, Object> auditView() {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("partId", partId);
        view.put("partLabel", partLabel);
        view.put("partRevision", partRevision);
        view.put("quantity", quantity);
        view.put("unitPrice", unitPrice);
        view.put("gstPercent", gstPercent);
        view.put("leadTimeDays", leadTimeDays);
        view.put("vendorId", vendorId);
        view.put("vendorUnitCost", vendorUnitCost);
        return view;
    }

    UUID getOrderId() { return orderId; }
    int getPosition() { return position; }
    UUID getPartId() { return partId; }
    String getPartLabel() { return partLabel; }
    int getPartRevision() { return partRevision; }
    String getDescription() { return description; }
    int getQuantity() { return quantity; }
    BigDecimal getUnitPrice() { return unitPrice; }
    BigDecimal getGstPercent() { return gstPercent; }
    int getLeadTimeDays() { return leadTimeDays; }
    UUID getVendorId() { return vendorId; }
    BigDecimal getVendorUnitCost() { return vendorUnitCost; }
    int getVendorLeadTimeDays() { return vendorLeadTimeDays; }
}

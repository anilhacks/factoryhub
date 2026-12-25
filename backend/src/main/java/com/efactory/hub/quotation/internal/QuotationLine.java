package com.efactory.hub.quotation.internal;

import com.efactory.hub.shared.persistence.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * A priced part on a quotation (ST-18.1). The unit cost is the chosen vendor's price plus material and
 * inspection per unit; the margin is the share of the price before GST (D-53), so price = cost / (1 - margin).
 */
@Entity
@Table(name = "quotation_line", schema = "quote")
class QuotationLine extends AuditedEntity {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    @Column(nullable = false, updatable = false)
    private UUID quotationId;

    @Column(nullable = false)
    private int position;

    @Column(nullable = false, updatable = false)
    private UUID partId;

    @Column(nullable = false)
    private String partLabel;

    @Column(nullable = false)
    private int partRevision;

    @Column(nullable = false)
    private String description;

    @Column(nullable = false)
    private int quantity;

    @Column(nullable = false)
    private UUID inviteId;

    @Column(nullable = false)
    private BigDecimal vendorUnitCost;

    @Column(nullable = false)
    private int vendorLeadTimeDays;

    @Column(nullable = false)
    private BigDecimal materialPerUnit = BigDecimal.ZERO;

    @Column(nullable = false)
    private BigDecimal inspectionPerUnit = BigDecimal.ZERO;

    @Column(nullable = false)
    private BigDecimal marginPercent;

    @Column(nullable = false)
    private BigDecimal unitPrice;

    @Column(nullable = false)
    private BigDecimal gstPercent;

    @Column(nullable = false)
    private int leadTimeDays;

    protected QuotationLine() {
    }

    QuotationLine(UUID quotationId, int position, UUID partId, String partLabel, int partRevision,
            String description, int quantity, UUID inviteId, BigDecimal vendorUnitCost, int vendorLeadTimeDays,
            BigDecimal marginPercent, BigDecimal gstPercent, int leadTimeDays) {
        this.quotationId = quotationId;
        this.position = position;
        this.partId = partId;
        this.partLabel = partLabel;
        this.partRevision = partRevision;
        this.description = description;
        this.quantity = quantity;
        this.inviteId = inviteId;
        this.vendorUnitCost = vendorUnitCost;
        this.vendorLeadTimeDays = vendorLeadTimeDays;
        this.marginPercent = marginPercent;
        this.gstPercent = gstPercent;
        this.leadTimeDays = leadTimeDays;
        price();
    }

    /** A copy for a new revision: Sales' own changes carry over. */
    QuotationLine copyFor(UUID quotationId) {
        QuotationLine copy = new QuotationLine(quotationId, position, partId, partLabel, partRevision, description,
                quantity, inviteId, vendorUnitCost, vendorLeadTimeDays, marginPercent, gstPercent, leadTimeDays);
        copy.edit(description, materialPerUnit, inspectionPerUnit, marginPercent, gstPercent, leadTimeDays);
        return copy;
    }

    void edit(String description, BigDecimal materialPerUnit, BigDecimal inspectionPerUnit,
            BigDecimal marginPercent, BigDecimal gstPercent, int leadTimeDays) {
        this.description = description;
        this.materialPerUnit = materialPerUnit;
        this.inspectionPerUnit = inspectionPerUnit;
        this.marginPercent = marginPercent;
        this.gstPercent = gstPercent;
        this.leadTimeDays = leadTimeDays;
        price();
    }

    private void price() {
        BigDecimal share = BigDecimal.ONE.subtract(marginPercent.divide(HUNDRED, 6, RoundingMode.HALF_UP));
        unitPrice = unitCost().divide(share, 2, RoundingMode.HALF_UP);
    }

    BigDecimal unitCost() {
        return vendorUnitCost.add(materialPerUnit).add(inspectionPerUnit);
    }

    BigDecimal amount() {
        return unitPrice.multiply(BigDecimal.valueOf(quantity)).setScale(2, RoundingMode.HALF_UP);
    }

    BigDecimal costAmount() {
        return unitCost().multiply(BigDecimal.valueOf(quantity)).setScale(2, RoundingMode.HALF_UP);
    }

    BigDecimal gstAmount() {
        return amount().multiply(gstPercent).divide(HUNDRED, 2, RoundingMode.HALF_UP);
    }

    /** The margin the rounded price actually gives, as a percentage of the price. */
    BigDecimal actualMarginPercent() {
        if (unitPrice.signum() == 0) {
            return BigDecimal.ZERO;
        }
        return unitPrice.subtract(unitCost()).multiply(HUNDRED).divide(unitPrice, 2, RoundingMode.HALF_UP);
    }

    Map<String, Object> auditView() {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("part", partLabel);
        view.put("quantity", quantity);
        view.put("inviteId", inviteId);
        view.put("vendorUnitCost", vendorUnitCost);
        view.put("materialPerUnit", materialPerUnit);
        view.put("inspectionPerUnit", inspectionPerUnit);
        view.put("marginPercent", marginPercent);
        view.put("unitPrice", unitPrice);
        view.put("gstPercent", gstPercent);
        view.put("leadTimeDays", leadTimeDays);
        return view;
    }

    UUID getQuotationId() {
        return quotationId;
    }

    int getPosition() {
        return position;
    }

    UUID getPartId() {
        return partId;
    }

    String getPartLabel() {
        return partLabel;
    }

    int getPartRevision() {
        return partRevision;
    }

    String getDescription() {
        return description;
    }

    int getQuantity() {
        return quantity;
    }

    UUID getInviteId() {
        return inviteId;
    }

    BigDecimal getVendorUnitCost() {
        return vendorUnitCost;
    }

    int getVendorLeadTimeDays() {
        return vendorLeadTimeDays;
    }

    BigDecimal getMaterialPerUnit() {
        return materialPerUnit;
    }

    BigDecimal getInspectionPerUnit() {
        return inspectionPerUnit;
    }

    BigDecimal getMarginPercent() {
        return marginPercent;
    }

    BigDecimal getUnitPrice() {
        return unitPrice;
    }

    BigDecimal getGstPercent() {
        return gstPercent;
    }

    int getLeadTimeDays() {
        return leadTimeDays;
    }
}

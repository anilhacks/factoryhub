package com.efactory.hub.vendor.internal;

import com.efactory.hub.shared.persistence.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * The commercial terms agreed with a vendor (FR-VO-13, ST-12.1): material handling cost, capacity and
 * payment terms. Hourly rates by machine type are its lines ({@code vendor.rate_card_line}).
 */
@Entity
@Table(name = "rate_card", schema = "vendor")
class RateCard extends AuditedEntity {

    @Column(nullable = false, updatable = false)
    private UUID vendorId;

    private BigDecimal materialHandlingCost;
    private String materialHandlingNote;
    private Integer capacityHoursPerMonth;
    private String capacityNote;
    private Integer paymentTermsDays;
    private String paymentTermsNote;
    private String notes;

    protected RateCard() {
    }

    RateCard(UUID vendorId) {
        this.vendorId = vendorId;
    }

    void update(BigDecimal materialHandlingCost, String materialHandlingNote, Integer capacityHoursPerMonth,
            String capacityNote, Integer paymentTermsDays, String paymentTermsNote, String notes) {
        this.materialHandlingCost = materialHandlingCost;
        this.materialHandlingNote = materialHandlingNote;
        this.capacityHoursPerMonth = capacityHoursPerMonth;
        this.capacityNote = capacityNote;
        this.paymentTermsDays = paymentTermsDays;
        this.paymentTermsNote = paymentTermsNote;
        this.notes = notes;
    }

    Map<String, Object> auditView() {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("materialHandlingCost", materialHandlingCost);
        view.put("materialHandlingNote", materialHandlingNote);
        view.put("capacityHoursPerMonth", capacityHoursPerMonth);
        view.put("capacityNote", capacityNote);
        view.put("paymentTermsDays", paymentTermsDays);
        view.put("paymentTermsNote", paymentTermsNote);
        view.put("notes", notes);
        return view;
    }

    UUID getVendorId() {
        return vendorId;
    }

    BigDecimal getMaterialHandlingCost() {
        return materialHandlingCost;
    }

    String getMaterialHandlingNote() {
        return materialHandlingNote;
    }

    Integer getCapacityHoursPerMonth() {
        return capacityHoursPerMonth;
    }

    String getCapacityNote() {
        return capacityNote;
    }

    Integer getPaymentTermsDays() {
        return paymentTermsDays;
    }

    String getPaymentTermsNote() {
        return paymentTermsNote;
    }

    String getNotes() {
        return notes;
    }
}

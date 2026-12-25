package com.efactory.hub.quotation;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * The quotation a client accepted (ST-18.3), for the Order module to lock into an order (ST-19.2). Carries the
 * chosen vendor and its cost per line for factoryHub staff and vendor POs; callers must never pass those to the
 * client (FR-CF-02).
 */
public interface AcceptedQuotations {

    /** The enquiry's accepted quotation, or empty if the client has not accepted one. */
    Optional<AcceptedQuotation> accepted(UUID rfqId);

    /**
     * @param number the Quotation Number with its revision, for example QTN-000001-R1
     */
    record AcceptedQuotation(UUID id, UUID rfqId, UUID customerId, String number, BigDecimal partsTotal,
            BigDecimal logisticsCharge, BigDecimal subtotal, BigDecimal gstAmount, BigDecimal total,
            String paymentTerms, String deliveryTerms, List<AcceptedLine> lines) {
    }

    /**
     * @param unitPrice       the client's price per unit, INR excluding GST
     * @param vendorUnitCost  the chosen vendor's price per unit, INR excluding GST (staff and vendor PO only)
     */
    record AcceptedLine(UUID partId, String partLabel, int partRevision, String description, int quantity,
            BigDecimal unitPrice, BigDecimal gstPercent, int leadTimeDays, UUID vendorId, BigDecimal vendorUnitCost,
            int vendorLeadTimeDays) {
    }
}

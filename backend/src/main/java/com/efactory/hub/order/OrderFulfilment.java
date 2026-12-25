package com.efactory.hub.order;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Orders for payments (EP-23) and dispatch (EP-24): totals, terms and vendor PO amounts, and the order's last two
 * steps, Dispatched and Delivered. Callers check who may see what; a customer never sees a vendor (FR-CF-02).
 */
public interface OrderFulfilment {

    Optional<FulfilmentOrder> summary(UUID orderId);

    /** Confirmed orders (with an Order Number) that are not cancelled, newest first. */
    List<FulfilmentOrder> confirmed();

    /** A customer's confirmed orders that are not cancelled, newest first. */
    List<FulfilmentOrder> confirmedOfCustomer(UUID customerId);

    /** The order's vendor POs that are not cancelled, oldest first. */
    List<VendorPoAmount> vendorPos(UUID orderId);

    Optional<VendorPoAmount> vendorPo(UUID vendorPoId);

    /** A vendor's PO by its PO Number, or empty if it is not that vendor's (or cancelled). */
    Optional<VendorPoAmount> vendorPoOf(UUID vendorId, String poNumber);

    /** Every vendor PO that is not cancelled, newest first (phase 1 volumes). */
    List<VendorPoAmount> openVendorPos();

    /**
     * In production → Dispatched when the goods are lifted (system action, gate {@code order-dispatch-ready},
     * audit-logged); refuses with the gate's reasons otherwise.
     */
    void dispatched(UUID orderId, String note);

    /** Dispatched → Delivered on proof of delivery (system action, audit-logged). */
    void delivered(UUID orderId, String note);

    /**
     * @param subtotal value before GST (parts and logistics charge)
     * @param status   the order status code; {@code clientStatusName} is what the client sees
     */
    record FulfilmentOrder(UUID id, UUID customerId, UUID rfqId, String orderNumber, String status,
            String clientStatusName, String customerName, BigDecimal subtotal, BigDecimal gstAmount,
            BigDecimal total, BigDecimal logisticsCharge, String paymentTerms, String deliveryTerms,
            Instant confirmedAt) {
    }

    /** A vendor PO's value (excl. GST) and the vendor's payment terms, copied from its rate card at issue. */
    record VendorPoAmount(UUID id, UUID orderId, String orderNumber, String poNumber, String refNo, UUID vendorId,
            BigDecimal total, Integer paymentTermsDays, String paymentTermsNote, Instant issuedAt) {
    }
}

package com.efactory.hub.order;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Vendor POs and their orders, for production tracking (EP-21). Callers check who may see what: a vendor only its
 * own POs, a customer only its own orders, and never the vendor behind them (FR-CF-02).
 */
public interface VendorPurchaseOrders {

    /** A vendor's PO by its PO Number, or empty if the PO is not that vendor's. */
    Optional<PurchaseOrder> ofVendor(UUID vendorId, String poNumber);

    Optional<PurchaseOrder> byId(UUID vendorPoId);

    /** The order's vendor POs that are not cancelled, oldest first. */
    List<PurchaseOrder> ofOrder(UUID orderId);

    Optional<OrderInfo> order(UUID orderId);

    /** A vendor's POs that are not cancelled, newest first. */
    List<PurchaseOrder> ofVendor(UUID vendorId);

    /** Every PO that is not cancelled, for dashboards (phase 1 volumes). */
    List<PurchaseOrder> open();

    /**
     * Moves the order to In production when its vendor POs are all issued (system action, audit-logged). Does
     * nothing when the order is already further on or still waiting for vendor POs.
     */
    void productionStarted(UUID orderId, String poNumber);

    /**
     * @param acknowledged whether the vendor has acknowledged the PO; production updates need it
     */
    record PurchaseOrder(UUID id, UUID orderId, String poNumber, String refNo, UUID vendorId, boolean acknowledged,
            boolean cancelled, Instant issuedAt, LocalDate dueDate) {
    }

    /**
     * @param orderNumber null until Sales confirms the order
     */
    record OrderInfo(UUID id, UUID customerId, String orderNumber, String status) {
    }
}

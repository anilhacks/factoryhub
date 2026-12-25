package com.efactory.hub.finance;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.util.UUID;

/** The payment part of the dispatch gate (FR-PS-16, ST-23.2, D-68), for the logistics module. */
public interface OrderPayments {

    PaymentPosition position(UUID orderId);

    /**
     * Emails the client (and Finance) that payment is needed before dispatch, when the order's required payment is
     * not met; does nothing otherwise. A system action, e.g. when the client clears dispatch of an unpaid order.
     */
    void requestIfDue(UUID orderId);

    /**
     * @param total            the order total including GST
     * @param received         receipts that are not voided
     * @param status           AWAITING_PAYMENT, PART_PAID, PAID or RELEASED (Finance released it for dispatch)
     * @param dispatchAllowed  the required payment is met: paid in full, or released by Finance
     */
    @Schema(requiredProperties = {"total", "received", "outstanding", "status", "statusName", "dispatchAllowed"})
    record PaymentPosition(BigDecimal total, BigDecimal received, BigDecimal outstanding, String status,
            String statusName, boolean dispatchAllowed) {
    }
}

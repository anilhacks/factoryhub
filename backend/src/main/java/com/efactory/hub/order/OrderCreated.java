package com.efactory.hub.order;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Sales confirmed a client's order (ST-19.2): prices and part revisions are now locked. Published once per order;
 * Operations, Finance and later modules (production, inspection, payment) start from here.
 */
public record OrderCreated(UUID orderId, String orderNumber, UUID rfqId, UUID customerId, BigDecimal total) {
}

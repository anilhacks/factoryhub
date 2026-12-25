package com.efactory.hub.logistics;

import java.time.Instant;
import java.util.UUID;

/** An order's shipment was delivered, with proof of delivery (ST-24.5); order closure (EP-25) follows it. */
public record OrderDelivered(UUID orderId, UUID customerId, Instant deliveredAt) {
}

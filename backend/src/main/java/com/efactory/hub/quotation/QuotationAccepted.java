package com.efactory.hub.quotation;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * The client accepted a quotation (ST-18.3): the order is created from it when the client's PO arrives (EP-19).
 *
 * @param number QTN-000001-R0
 * @param total  INR including GST
 */
public record QuotationAccepted(UUID rfqId, UUID quotationId, UUID customerId, String number, BigDecimal total) {
}

package com.efactory.hub.rfq;

import java.util.UUID;

/**
 * An RFQ reached In back office review (FR-OR-03): a customer submitted it or Sales verified the enquiry.
 * The Anonymisation module assigns its Ref No. (ST-15.1). Published inside the transaction that moved it.
 */
public record RfqSubmitted(UUID rfqId, String leadNumber, UUID customerId) {
}

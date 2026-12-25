package com.efactory.hub.quotation;

import java.util.UUID;

/**
 * A vendor submitted or changed its quote on an RFQ (ST-17.4).
 *
 * @param edition 1 for the first submission, then +1 per change
 */
public record VendorQuoteSubmitted(UUID rfqId, UUID vendorId, UUID inviteId, String refNo, int edition) {
}

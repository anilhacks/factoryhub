package com.efactory.hub.anonymisation;

import java.util.UUID;

/**
 * Anonymised drawings of an RFQ were released to vendors after the checklist and, when required, a second
 * engineer's check (ST-15.3). Vendor RFQs (EP-17) may be sent from now on.
 */
public record DrawingsReleased(UUID rfqId, String refNo, int releaseNo) {
}

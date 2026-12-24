package com.efactory.hub.rfq;

import java.util.UUID;

/**
 * A part of an RFQ in engineering got a new revision (ST-14.4). A release of drawings made before it is out of
 * date until the changed files are anonymised and released again.
 */
public record PartRevised(UUID rfqId, UUID partId, int revision, String changeNote) {
}

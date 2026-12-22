package com.efactory.hub.fieldaudit;

import java.util.UUID;

/** A site visit found the vendor's address does not match its records (FR-VO-06); the vendor was told why. */
public record VendorLocationFlagged(UUID vendorId, String reason, UUID flaggedBy) {
}

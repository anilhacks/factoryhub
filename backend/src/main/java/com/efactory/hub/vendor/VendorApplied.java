package com.efactory.hub.vendor;

import java.util.UUID;

/**
 * A vendor registered its basic company details and is now Applied (FR-VO-01, FR-VO-01a, D-17).
 *
 * @param invitedBy         the factoryHub user who invited them, or null for self-registration
 * @param possibleDuplicate true when a vendor with a similar name exists and Vendor Management should check
 */
public record VendorApplied(UUID vendorId, String companyName, UUID invitedBy, boolean possibleDuplicate) {
}

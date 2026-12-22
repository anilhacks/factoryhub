package com.efactory.hub.vendor;

import java.util.UUID;

/** A vendor became active with its Vendor ID (FR-VO-16); for ERP sync once O-01 is decided. */
public record VendorApproved(UUID vendorId, String vendorNumber, String companyName, UUID activatedBy) {
}

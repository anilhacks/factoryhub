/**
 * Vendor module. Registration, desk screening, skills and tier, machines, commercials, Vendor ID, scorecard.
 * <p>
 * Public API: {@link com.efactory.hub.vendor.VendorDirectory}, the vendors that may receive RFQs with their skills
 * and audit-verified machines (D-47).
 * <p>
 * PostgreSQL schema: vendor. Other modules use only the public types in this package
 * or the events it publishes; sub-packages are internal.
 */
@ApplicationModule(displayName = "Vendor")
package com.efactory.hub.vendor;

import org.springframework.modulith.ApplicationModule;

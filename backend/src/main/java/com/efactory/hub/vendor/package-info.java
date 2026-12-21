/**
 * Vendor module. Registration, desk screening, skills and tier, machines, commercials, Vendor ID, scorecard.
 * <p>
 * PostgreSQL schema: vendor. Other modules use only the public types in this package
 * or the events it publishes; sub-packages are internal.
 */
@ApplicationModule(displayName = "Vendor")
package com.efactory.hub.vendor;

import org.springframework.modulith.ApplicationModule;

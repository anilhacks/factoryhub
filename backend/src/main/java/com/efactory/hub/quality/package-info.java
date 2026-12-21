/**
 * Quality & inspection module. QAP, CTQ parameters, hold points, inspection results, NCRs, QC document approval.
 * <p>
 * PostgreSQL schema: quality. Other modules use only the public types in this package
 * or the events it publishes; sub-packages are internal.
 */
@ApplicationModule(displayName = "Quality & inspection")
package com.efactory.hub.quality;

import org.springframework.modulith.ApplicationModule;

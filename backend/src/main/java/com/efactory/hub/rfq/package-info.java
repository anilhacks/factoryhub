/**
 * RFQ & engineering module. RFQs, parts, revisions, feasibility and DFM notes, engineering queries, vendor shortlist.
 * <p>
 * PostgreSQL schema: rfq. Other modules use only the public types in this package
 * or the events it publishes; sub-packages are internal.
 */
@ApplicationModule(displayName = "RFQ & engineering")
package com.efactory.hub.rfq;

import org.springframework.modulith.ApplicationModule;

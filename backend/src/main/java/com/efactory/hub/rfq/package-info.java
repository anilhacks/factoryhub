/**
 * RFQ & engineering module. RFQs, parts, revisions, feasibility and DFM notes, engineering queries, vendor shortlist.
 * <p>
 * Enquiries captured by Sales and RFQs raised by customers, with multi-part revisions (EP-14). Public API:
 * {@link com.efactory.hub.rfq.RfqDrawings} for the Anonymisation module, and the events
 * {@link com.efactory.hub.rfq.RfqSubmitted} and {@link com.efactory.hub.rfq.PartRevised}.
 * <p>
 * PostgreSQL schema: rfq. Other modules use only the public types in this package
 * or the events it publishes; sub-packages are internal.
 */
@ApplicationModule(displayName = "RFQ & engineering")
package com.efactory.hub.rfq;

import org.springframework.modulith.ApplicationModule;

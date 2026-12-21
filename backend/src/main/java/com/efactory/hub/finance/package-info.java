/**
 * Finance & payments module. Credit limits, receipts, payment gate before dispatch, vendor payment schedule (vendor terms, independent of customer receipt), invoices via ERP.
 * <p>
 * PostgreSQL schema: finance. Other modules use only the public types in this package
 * or the events it publishes; sub-packages are internal.
 */
@ApplicationModule(displayName = "Finance & payments")
package com.efactory.hub.finance;

import org.springframework.modulith.ApplicationModule;

/**
 * Production tracking module. Stage updates from vendors, planned versus actual dates, late-stage alerts.
 * <p>
 * Built for EP-21 (D-61): stages fixed in configuration ({@code factoryhub.production.stages}); a vendor reports
 * them in order on an acknowledged PO (the first moves the order to In production); Operations edits planned dates
 * and corrects a stage with a reason; the client sees stage names and dates only. Uses
 * {@code VendorPurchaseOrders} (order). Late-stage alerts and tasks come in phase 2.
 * <p>
 * PostgreSQL schema: prod. Other modules use only the public types in this package
 * or the events it publishes; sub-packages are internal.
 */
@ApplicationModule(displayName = "Production tracking")
package com.efactory.hub.production;

import org.springframework.modulith.ApplicationModule;

/**
 * Quotation module. Vendor quotes, comparison, costing with margin, approvals, quote PDFs and revisions.
 * <p>
 * PostgreSQL schema: quote. Other modules use only the public types in this package
 * or the events it publishes; sub-packages are internal.
 */
@ApplicationModule(displayName = "Quotation")
package com.efactory.hub.quotation;

import org.springframework.modulith.ApplicationModule;

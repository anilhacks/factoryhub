/**
 * Quotation module. Vendor quotes, comparison, costing with margin, approvals, quote PDFs and revisions.
 * <p>
 * Vendor RFQ distribution and quoting (EP-17, D-47 to D-49): the shortlist from vendor skills, invites with a due
 * date once parts are reviewed and the anonymised drawings released, the vendor's inbox by Ref No. with
 * watermarked and logged downloads (ST-15.5), vendor quotes, the comparison and the vendor chosen per part.
 * <p>
 * Customer quotation and follow-up (EP-18, D-52 to D-56): the costing sheet from the chosen vendors' quotes with a
 * margin per line, approval below the threshold, the Quotation Number (QTN-000001-R0) and PDF from the
 * CUSTOMER_QUOTATION template, the client's accept, reject or revision request, follow-ups, the expiry reminder
 * and lost reasons. Nothing that names a vendor, its cost or the margin reaches the client.
 * Public API: the events {@link com.efactory.hub.quotation.VendorQuoteSubmitted} and
 * {@link com.efactory.hub.quotation.QuotationAccepted}.
 * <p>
 * PostgreSQL schema: quote. Other modules use only the public types in this package
 * or the events it publishes; sub-packages are internal.
 */
@ApplicationModule(displayName = "Quotation")
package com.efactory.hub.quotation;

import org.springframework.modulith.ApplicationModule;

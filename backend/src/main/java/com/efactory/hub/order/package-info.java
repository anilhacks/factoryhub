/**
 * Order module. Customer PO, Order Number, handover to Operations, vendor POs, order status. Schema is 'orders' because ORDER is a reserved SQL word.
 * <p>
 * Order creation and vendor POs (EP-19, ST-20.1, ST-20.2; D-57 to D-60): the client's PO against its accepted
 * quotation ({@link com.efactory.hub.quotation.AcceptedQuotations}), checked against the quotation total; Sales
 * confirms it with an Order Number, which locks prices and part revisions and wins the enquiry; Operations accepts it
 * and issues one PO per chosen vendor with the anonymised drawings of the locked revisions; the vendor sees the PO by
 * PO Number and Ref No. only and acknowledges or queries it. Public API: the event
 * {@link com.efactory.hub.order.OrderCreated}.
 * <p>
 * PostgreSQL schema: orders. Other modules use only the public types in this package
 * or the events it publishes; sub-packages are internal.
 */
@ApplicationModule(displayName = "Order")
package com.efactory.hub.order;

import org.springframework.modulith.ApplicationModule;

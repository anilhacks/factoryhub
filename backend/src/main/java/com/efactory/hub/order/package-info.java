/**
 * Order module. Customer PO, Order Number, handover to Operations, vendor POs, order status. Schema is 'orders' because ORDER is a reserved SQL word.
 * <p>
 * PostgreSQL schema: orders. Other modules use only the public types in this package
 * or the events it publishes; sub-packages are internal.
 */
@ApplicationModule(displayName = "Order")
package com.efactory.hub.order;

import org.springframework.modulith.ApplicationModule;

/**
 * Logistics module. Shipment booking, delivery scope routing, ETA, tracking, proof of delivery.
 * <p>
 * PostgreSQL schema: logistics. Other modules use only the public types in this package
 * or the events it publishes; sub-packages are internal.
 */
@ApplicationModule(displayName = "Logistics")
package com.efactory.hub.logistics;

import org.springframework.modulith.ApplicationModule;

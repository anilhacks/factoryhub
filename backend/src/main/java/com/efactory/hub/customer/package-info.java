/**
 * Customer module. Leads, company profile, KYC review, manufacturing needs, RM assignment, payment terms, Customer ID.
 * <p>
 * PostgreSQL schema: customer. Other modules use only the public types in this package
 * or the events it publishes; sub-packages are internal.
 */
@ApplicationModule(displayName = "Customer")
package com.efactory.hub.customer;

import org.springframework.modulith.ApplicationModule;

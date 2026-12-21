/**
 * Production tracking module. Stage updates from vendors, planned versus actual dates, late-stage alerts.
 * <p>
 * PostgreSQL schema: prod. Other modules use only the public types in this package
 * or the events it publishes; sub-packages are internal.
 */
@ApplicationModule(displayName = "Production tracking")
package com.efactory.hub.production;

import org.springframework.modulith.ApplicationModule;

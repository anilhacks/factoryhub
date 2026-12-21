/**
 * Reporting & audit log module. Dashboards, KPIs, exports, immutable audit trail of every change.
 * <p>
 * PostgreSQL schema: report, audit_log. Other modules use only the public types in this package
 * or the events it publishes; sub-packages are internal.
 */
@ApplicationModule(displayName = "Reporting & audit log")
package com.efactory.hub.reporting;

import org.springframework.modulith.ApplicationModule;

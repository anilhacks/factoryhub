/**
 * Field audit module. Site visits with location checks, GPS and photo evidence (EP-10); infrastructure and
 * QMS checklists scored 0 to 5, machine and calibration checks, certificates, sample job or FAI, and CAPA
 * with its re-audit timer (EP-11); the pre-qualification report.
 * <p>
 * Vendor status, history and audit stay in the Vendor module: this module moves the vendor through
 * {@link com.efactory.hub.vendor.VendorOnboarding}. Public API: {@link com.efactory.hub.fieldaudit.VendorLocationFlagged}.
 * PostgreSQL schema: field_audit. Sub-packages are internal.
 */
@ApplicationModule(displayName = "Field audit")
package com.efactory.hub.fieldaudit;

import org.springframework.modulith.ApplicationModule;

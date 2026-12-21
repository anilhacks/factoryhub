/**
 * Field audit module. Site visits, GPS and photo evidence, infrastructure, technical and QMS checklists, CAPA timers.
 * <p>
 * PostgreSQL schema: field_audit. Other modules use only the public types in this package
 * or the events it publishes; sub-packages are internal.
 */
@ApplicationModule(displayName = "Field audit")
package com.efactory.hub.fieldaudit;

import org.springframework.modulith.ApplicationModule;

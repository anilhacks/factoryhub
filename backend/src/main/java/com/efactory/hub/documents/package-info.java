/**
 * Documents & e-sign module. File records, presigned URLs, templates, NDA/MSA/SLA/QAP signing, expiry reminders.
 * <p>
 * PostgreSQL schema: docs. Other modules use only the public types in this package
 * or the events it publishes; sub-packages are internal.
 */
@ApplicationModule(displayName = "Documents & e-sign")
package com.efactory.hub.documents;

import org.springframework.modulith.ApplicationModule;

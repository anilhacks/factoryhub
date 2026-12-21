/**
 * Anonymisation module. Strips client identity, assigns factoryHub Ref No., checklist, second-person check, release to vendors. Only this module writes to the anonymised bucket.
 * <p>
 * PostgreSQL schema: anon. Other modules use only the public types in this package
 * or the events it publishes; sub-packages are internal.
 */
@ApplicationModule(displayName = "Anonymisation")
package com.efactory.hub.anonymisation;

import org.springframework.modulith.ApplicationModule;

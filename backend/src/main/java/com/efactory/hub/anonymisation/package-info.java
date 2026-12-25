/**
 * Anonymisation module. Strips client identity, assigns factoryHub Ref No., checklist, second-person check, release to vendors. Only this module writes to the anonymised bucket.
 * <p>
 * PDF and image drawings are flattened by the server (title block replaced, areas masked, metadata gone); other
 * formats are cleaned by an engineer and checked in through {@link com.efactory.hub.documents.AnonymisedStore}
 * (D-41). The gate {@code rfq-drawings-released} is the hard gate "no vendor RFQ before anonymisation is
 * confirmed" (FR-WF-02). Public API: {@link com.efactory.hub.anonymisation.DrawingsReleased}, and
 * {@link com.efactory.hub.anonymisation.ReleasedDrawings} for the files vendors may download (D-50).
 * <p>
 * PostgreSQL schema: anon. Other modules use only the public types in this package
 * or the events it publishes; sub-packages are internal.
 */
@ApplicationModule(displayName = "Anonymisation")
package com.efactory.hub.anonymisation;

import org.springframework.modulith.ApplicationModule;

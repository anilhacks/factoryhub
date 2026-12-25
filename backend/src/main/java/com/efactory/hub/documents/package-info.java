/**
 * Documents &amp; e-sign module. File records, uploads straight to storage in resumable parts (ST-03.1),
 * time-limited download links with an access log (ST-03.2), later templates and NDA/MSA/SLA/QAP signing.
 * <p>
 * Public API: {@link com.efactory.hub.documents.Files}, {@link com.efactory.hub.documents.FileInfo},
 * {@link com.efactory.hub.documents.FilePurpose}, {@link com.efactory.hub.documents.DrawingPages}
 * (page previews for marking areas) and {@link com.efactory.hub.documents.Watermarks} (vendor download stamps, D-49). Storage sits behind a port with an S3 adapter (D-23).
 * PostgreSQL schema: docs.
 */
@ApplicationModule(displayName = "Documents & e-sign")
package com.efactory.hub.documents;

import org.springframework.modulith.ApplicationModule;

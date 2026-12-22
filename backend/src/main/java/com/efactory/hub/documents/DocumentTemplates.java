package com.efactory.hub.documents;

import java.util.Map;
import java.util.UUID;

/**
 * Generates documents from the templates admins maintain (ST-03.4, D-31, D-32): the current version of a
 * template, its {@code {{field}}} merge fields filled from {@code fields}, rendered to PDF and stored as a
 * file of the given purpose for the given company. The caller is recorded as the file's creator.
 */
public interface DocumentTemplates {

    GeneratedDocument generate(String templateCode, Map<String, String> fields, FilePurpose purpose, UUID tenantId,
            String fileName);
}

package com.efactory.hub.documents;

import java.util.UUID;

/**
 * Renders a report the server compiles, such as a pre-qualification report (ST-10.5), to PDF and stores it.
 * The text uses the template markup ({@code # } title, {@code ## } heading, {@code - } bullet) plus
 * {@code !image:<file ID> caption} lines that place an uploaded JPEG or PNG photo. The caller is recorded
 * as the file's creator.
 */
public interface Reports {

    FileInfo render(String text, String footer, FilePurpose purpose, UUID tenantId, String fileName);
}

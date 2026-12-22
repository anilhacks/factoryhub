package com.efactory.hub.documents;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;
import java.util.UUID;

/** An uploaded, accepted file, as other modules see it. Never carries a storage location or URL. */
@Schema(requiredProperties = {"id", "purpose", "fileName", "contentType", "sizeBytes", "uploadedAt"})
public record FileInfo(UUID id, FilePurpose purpose, UUID tenantId, String fileName, String contentType,
        long sizeBytes, Instant uploadedAt) {
}

package com.efactory.hub.documents.internal;

import com.efactory.hub.documents.FileInfo;
import com.efactory.hub.documents.FilePurpose;
import com.efactory.hub.documents.Reports;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Set;
import java.util.UUID;

/** Reports with photos (ST-10.5). Only finished image uploads are placed; anything else is marked unavailable. */
@Service
class ReportService implements Reports {

    private static final Logger log = LoggerFactory.getLogger(ReportService.class);
    private static final Set<String> IMAGE_TYPES = Set.of("image/jpeg", "image/png");
    private static final long MAX_IMAGE_BYTES = 15L * 1024 * 1024;

    private final StoredFileRepository storedFiles;
    private final ObjectStorage storage;
    private final FileService files;

    ReportService(StoredFileRepository storedFiles, ObjectStorage storage, FileService files) {
        this.storedFiles = storedFiles;
        this.storage = storage;
        this.files = files;
    }

    @Override
    @Transactional
    public FileInfo render(String text, String footer, FilePurpose purpose, UUID tenantId, String fileName) {
        byte[] pdf = new PdfRenderer(this::image).render(text, footer);
        return files.storeGenerated(purpose, tenantId, fileName, "application/pdf", pdf);
    }

    private byte[] image(UUID fileId) {
        StoredFile file = storedFiles.findById(fileId).orElse(null);
        if (file == null || file.getStatus() != FileStatus.AVAILABLE || !IMAGE_TYPES.contains(file.getContentType())
                || file.info().sizeBytes() > MAX_IMAGE_BYTES) {
            return null;
        }
        try {
            return storage.read(file.getBucket(), file.getObjectKey());
        } catch (RuntimeException failure) {
            log.warn("Could not read photo {} for a report: {}", fileId, failure.getMessage());
            return null;
        }
    }
}

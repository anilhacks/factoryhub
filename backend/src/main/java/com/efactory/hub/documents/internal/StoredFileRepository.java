package com.efactory.hub.documents.internal;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

interface StoredFileRepository extends JpaRepository<StoredFile, UUID> {

    List<StoredFile> findTop100ByStatusAndUploadExpiresAtBefore(FileStatus status, Instant now);
}

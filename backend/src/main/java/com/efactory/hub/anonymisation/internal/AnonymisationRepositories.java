package com.efactory.hub.anonymisation.internal;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Repositories of the Anonymisation module. */
final class AnonymisationRepositories {

    private AnonymisationRepositories() {
    }
}

interface AnonymisedFileRepository extends JpaRepository<AnonymisedFile, UUID> {

    List<AnonymisedFile> findByRfqId(UUID rfqId);

    Optional<AnonymisedFile> findByRfqIdAndSourceFileId(UUID rfqId, UUID sourceFileId);
}

interface ReleaseRepository extends JpaRepository<Release, UUID> {

    List<Release> findByRfqIdOrderByReleaseNoDesc(UUID rfqId);

    Optional<Release> findByIdAndRfqId(UUID id, UUID rfqId);
}

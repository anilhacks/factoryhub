package com.efactory.hub.anonymisation;

import com.efactory.hub.documents.FileInfo;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * What vendors may be given of an RFQ (FR-CF-01, ST-17.3): its Ref No. and the anonymised copies in its latest
 * release. No permission check and no customer data: the caller decides who sees it. Files excluded from the
 * release are not listed.
 */
public interface ReleasedDrawings {

    Optional<String> refNo(UUID rfqId);

    /** The RFQ with this Ref No., if any. */
    Optional<UUID> rfqByRef(String refNo);

    /** The latest release, if the drawings were ever released (and the release not withdrawn). */
    Optional<ReleasedSet> latest(UUID rfqId);

    /**
     * @param current the release still covers exactly the RFQ's current files (no part revised since)
     */
    record ReleasedSet(String refNo, int releaseNo, Instant releasedAt, boolean current, List<ReleasedFile> files) {
    }

    /** One anonymised copy, and the original it was made from (for staff to place it on its part). */
    record ReleasedFile(UUID sourceFileId, FileInfo file) {
    }
}

package com.efactory.hub.rfq;

import com.efactory.hub.documents.FileInfo;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * What the Anonymisation module may read about an RFQ (FR-OR-04): the RFQ itself and the original files on
 * each part's current revision. Read-only; the caller must be factoryHub staff with {@code rfq:view}.
 */
public interface RfqDrawings {

    /** The RFQ, or RFQ_NOT_FOUND (404). */
    RfqCard rfq(UUID rfqId);

    /** Files on the current revision of every part still on the RFQ, in part and file order. */
    List<SourceFile> currentFiles(UUID rfqId);

    /**
     * IDs of the same files, without the staff check: for gates, which may run for any caller. Carries no names
     * or content.
     */
    Set<UUID> currentFileIds(UUID rfqId);

    /**
     * @param inEngineering true from In back office review onwards (and not closed): drawings may be
     *                      anonymised and released then
     */
    record RfqCard(UUID id, String leadNumber, String title, String status, String statusName, UUID customerId,
            UUID engineerUserId, boolean inEngineering) {
    }

    /**
     * One original file to anonymise.
     *
     * @param partLabel P-01, P-02 ...: how vendors will know the part
     * @param kind      DRAWING_2D, MODEL_3D, BOM, TOLERANCE_SPEC or OTHER
     */
    record SourceFile(UUID partId, String partLabel, String partName, int revision, String kind, FileInfo file) {
    }
}

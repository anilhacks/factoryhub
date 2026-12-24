package com.efactory.hub.anonymisation.internal;

import com.efactory.hub.rfq.RfqDrawings;
import com.efactory.hub.workflow.GateResult;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * The hard gate "no vendor RFQ before anonymisation is confirmed" (FR-CF-01, D-41): the latest release is
 * RELEASED and covers exactly the RFQ's current files. Kept apart from the service so the gate bean does not
 * depend on the workflow engine.
 */
@Component
class ReleaseGate {

    private final ReleaseRepository releases;
    private final RfqDrawings drawings;

    ReleaseGate(ReleaseRepository releases, RfqDrawings drawings) {
        this.releases = releases;
        this.drawings = drawings;
    }

    @Transactional(readOnly = true)
    GateResult check(UUID rfqId) {
        return releases.findByRfqIdOrderByReleaseNoDesc(rfqId).stream()
                .filter(release -> release.getStatus() == Release.Status.RELEASED).findFirst()
                .map(release -> release.sourceFiles().equals(drawings.currentFileIds(rfqId)) ? GateResult.pass()
                        : GateResult.fail("DRAWINGS_OUTDATED",
                                "Parts changed after the drawings were released: anonymise and release them again"))
                .orElseGet(() -> GateResult.fail("DRAWINGS_NOT_RELEASED",
                        "Anonymised drawings must be released (checklist and second check) before vendors see the RFQ"));
    }
}

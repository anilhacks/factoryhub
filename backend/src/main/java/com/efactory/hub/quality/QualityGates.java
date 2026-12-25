package com.efactory.hub.quality;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Quality gates for other modules (D-64). Production asks before a vendor reports a stage and tells Quality when a
 * stage with a hold point is reached; dispatch (EP-24) asks whether an order may leave.
 */
public interface QualityGates {

    /**
     * Why the vendor may not report a stage yet, or empty if it may: a stage that reaches a hold point needs the
     * order's QAP approved by the client; every earlier hold point of the QAP must be cleared on this PO.
     *
     * @param holdPoint the hold point the stage reaches, or null
     * @param earlier   the hold points of the stages before it
     */
    Optional<String> blockReason(UUID orderId, UUID vendorPoId, HoldPoint holdPoint, List<HoldPoint> earlier);

    /** As {@link #blockReason}, refusing with QAP_NOT_APPROVED or HOLD_POINT_NOT_CLEARED (409). */
    void checkBeforeStage(UUID orderId, UUID vendorPoId, HoldPoint holdPoint, List<HoldPoint> earlier);

    /**
     * A vendor PO reached a stage with this hold point: when the approved QAP has it and no inspection is open or
     * passed, an inspection is requested from Quality. Does nothing otherwise.
     */
    void stageReached(UUID orderId, UUID vendorPoId, HoldPoint holdPoint);

    /**
     * The quality part of the dispatch gate (FR-WF-02): the QAP is approved, every hold point of it is cleared on
     * every vendor PO, and the client approved the QC documents.
     */
    boolean dispatchReady(UUID orderId);

    /** What still stops the quality part of the dispatch gate, in words; empty when it is met (ST-24.2). */
    List<String> dispatchMissing(UUID orderId);

    /**
     * When every hold point of the order's approved QAP was cleared on this vendor PO (the latest such inspection
     * or concession), or empty while one is not: the "inspection pass" a vendor payable waits for (FR-PS-20).
     */
    Optional<Instant> inspectionPassed(UUID vendorPoId);
}

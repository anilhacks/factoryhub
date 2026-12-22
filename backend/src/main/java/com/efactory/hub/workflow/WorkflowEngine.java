package com.efactory.hub.workflow;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

/**
 * Performs workflow actions (ST-02.1). The owning module calls {@link #perform} in the transaction that
 * changes its record and then sets the returned status; the engine has already checked the action is
 * allowed from the current status, that the caller may perform it, that a required reason was given
 * and that its gates pass, logged it, closed the record's open tasks and opened the action's task.
 * <p>
 * Failures are problem responses: ACTION_NOT_ALLOWED (409) from the wrong status, FORBIDDEN (403),
 * REASON_REQUIRED (400), or the failing gate's own code (409).
 */
public interface WorkflowEngine {

    /** Performs an action for the signed-in user; returns the new status. */
    String perform(String workflow, String action, RecordRef record, String currentStatus, String reason);

    /** Performs a SYSTEM action (no user permission applies); returns the new status. */
    String performAsSystem(String workflow, String action, RecordRef record, String currentStatus, String reason);

    /** Actions the signed-in user could perform now, gates not yet checked; for showing buttons. */
    List<String> availableActions(String workflow, RecordRef record, String currentStatus);

    /** Display name of a status, for example "KYC submitted". */
    String statusName(String workflow, String status);

    /** Hard gate check for other modules (FR-WF-02): throws the gate's problem if it fails. */
    void requireGate(String gate, UUID recordId);

    /** Runs a gate without throwing. */
    GateResult checkGate(String gate, UUID recordId);

    /**
     * Opens a task for work a record needs without an action, for example checking a document the
     * customer uploaded (ST-02.3). Does nothing if the record already has an open task with this code.
     * Like action tasks it closes with the record's next action, or by {@link #closeTasks}.
     */
    void openTask(String workflow, RecordRef record, String taskCode, String title, String permission,
            Duration dueIn, List<String> escalateTo);

    /** Closes the record's open tasks with this code, recording the outcome. */
    void closeTasks(UUID recordId, String taskCode, String outcome);
}

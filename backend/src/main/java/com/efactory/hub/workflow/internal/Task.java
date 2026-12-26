package com.efactory.hub.workflow.internal;

import com.efactory.hub.shared.persistence.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** A back office task opened by a workflow action (ST-02.3). */
@Entity
@Table(name = "task", schema = "wf")
class Task extends AuditedEntity {

    @Column(nullable = false, updatable = false)
    private String workflow;

    @Column(nullable = false, updatable = false)
    private String taskCode;

    @Column(nullable = false, updatable = false)
    private UUID recordId;

    @Column(updatable = false)
    private UUID tenantId;

    @Column(nullable = false)
    private String recordLabel;

    private String link;

    @Column(nullable = false)
    private String title;

    @Column(nullable = false)
    private String permission;

    @Column(nullable = false)
    private String escalateTo;

    @Column(nullable = false)
    private String status;

    private UUID assigneeId;
    private UUID assignedBy;
    private Instant assignedAt;
    private String assignedHow;

    @Column(nullable = false)
    private Instant dueAt;

    private Instant escalatedAt;
    private Instant closedAt;
    private UUID closedBy;
    private String outcome;

    protected Task() {
    }

    Task(String workflow, String taskCode, UUID recordId, UUID tenantId, String recordLabel, String link,
            String title, String permission, String escalateTo, Instant dueAt) {
        this.workflow = workflow;
        this.taskCode = taskCode;
        this.recordId = recordId;
        this.tenantId = tenantId;
        this.recordLabel = recordLabel;
        this.link = link;
        this.title = title;
        this.permission = permission;
        this.escalateTo = escalateTo;
        this.status = "OPEN";
        this.dueAt = dueAt;
    }

    void close(String outcome, UUID by, Instant now) {
        this.status = "DONE";
        this.outcome = outcome;
        this.closedBy = by;
        this.closedAt = now;
    }

    boolean isOpen() {
        return "OPEN".equals(status);
    }

    /** Sets or clears the assignee; {@code how} is TAKEN, ASSIGNED or RULE (null when cleared). */
    void assign(UUID userId, String how, UUID by, Instant now) {
        this.assigneeId = userId;
        this.assignedHow = userId == null ? null : how;
        this.assignedBy = userId == null ? null : by;
        this.assignedAt = userId == null ? null : now;
    }

    String getAssignedHow() {
        return assignedHow;
    }

    Instant getAssignedAt() {
        return assignedAt;
    }

    void escalated(Instant now) {
        this.escalatedAt = now;
    }

    String getWorkflow() {
        return workflow;
    }

    String getTaskCode() {
        return taskCode;
    }

    UUID getRecordId() {
        return recordId;
    }

    String getRecordLabel() {
        return recordLabel;
    }

    String getLink() {
        return link;
    }

    String getTitle() {
        return title;
    }

    String getPermission() {
        return permission;
    }

    String getEscalateTo() {
        return escalateTo;
    }

    String getStatus() {
        return status;
    }

    UUID getAssigneeId() {
        return assigneeId;
    }

    Instant getDueAt() {
        return dueAt;
    }

    Instant getEscalatedAt() {
        return escalatedAt;
    }

    Instant getClosedAt() {
        return closedAt;
    }

    String getOutcome() {
        return outcome;
    }
}

/**
 * Workflow engine module. Status machines defined in {@code workflows.yml} (ST-02.1, FR-WF-01), named
 * hard gates (ST-02.2, FR-WF-02), the back office task inbox with SLAs and escalation (ST-02.3).
 * <p>
 * Public API: {@link com.efactory.hub.workflow.WorkflowEngine}, {@link com.efactory.hub.workflow.Gate},
 * {@link com.efactory.hub.workflow.GateResult}, {@link com.efactory.hub.workflow.RecordRef}. Owning modules
 * keep their record's status column; the engine decides whether an action is allowed, logs it and keeps
 * the tasks. PostgreSQL schema: wf (also holds the event outbox).
 */
@ApplicationModule(displayName = "Workflow engine")
package com.efactory.hub.workflow;

import org.springframework.modulith.ApplicationModule;

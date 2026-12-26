package com.efactory.hub.workflow.internal;

import com.efactory.hub.iam.Caller;
import com.efactory.hub.shared.web.ApiPaths;
import com.efactory.hub.workflow.internal.TaskAssignmentService.AssignTaskInput;
import com.efactory.hub.workflow.internal.TaskAssignmentService.AssignableStaffView;
import com.efactory.hub.workflow.internal.TaskAssignmentService.RuleInput;
import com.efactory.hub.workflow.internal.TaskAssignmentService.RuleView;
import com.efactory.hub.workflow.internal.TaskService.TaskView;
import com.efactory.hub.workflow.internal.WorkflowProperties.Action;
import com.efactory.hub.workflow.internal.WorkflowProperties.Definition;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/** Task inbox (ST-02.3) and a read-only view of the status machines (ST-02.1). */
@Tag(name = "Workflow")
@RestController
class WorkflowController {

    private final TaskService tasks;
    private final TaskAssignmentService assignment;
    private final DefaultWorkflowEngine engine;

    WorkflowController(TaskService tasks, TaskAssignmentService assignment, DefaultWorkflowEngine engine) {
        this.tasks = tasks;
        this.assignment = assignment;
        this.engine = engine;
    }

    @Operation(operationId = "listTasks", summary = "My task inbox: open (default), mine or done (last 30 days)")
    @GetMapping(ApiPaths.V1 + "/tasks")
    List<TaskView> list(@RequestParam(required = false) String view) {
        return tasks.inbox(view);
    }

    @Operation(operationId = "takeTask", summary = "Assign a task to myself")
    @PostMapping(ApiPaths.V1 + "/tasks/{id}/take")
    TaskView take(@PathVariable UUID id) {
        return tasks.take(id);
    }

    @Operation(operationId = "releaseTask", summary = "Unassign a task")
    @PostMapping(ApiPaths.V1 + "/tasks/{id}/release")
    TaskView release(@PathVariable UUID id) {
        return tasks.release(id);
    }

    @Operation(operationId = "assignTask", summary = "Assign a task to a member of staff, or clear it (task:assign)")
    @PostMapping(ApiPaths.V1 + "/tasks/{id}/assign")
    TaskView assign(@PathVariable UUID id, @RequestBody AssignTaskInput input) {
        return tasks.view(assignment.assign(id, input.userId()));
    }

    @Operation(operationId = "listAssignableStaff", summary = "Active staff and their permissions (task:assign)")
    @GetMapping(ApiPaths.V1 + "/tasks/assignable-staff")
    List<AssignableStaffView> assignableStaff() {
        return assignment.assignableStaff();
    }

    @Operation(operationId = "listTaskAssignmentRules", summary = "Auto-assignment rules (task:assign)")
    @GetMapping(ApiPaths.V1 + "/settings/task-assignment-rules")
    List<RuleView> rules() {
        return assignment.listRules();
    }

    @Operation(operationId = "createTaskAssignmentRule", summary = "Add an auto-assignment rule (task:assign)")
    @PostMapping(ApiPaths.V1 + "/settings/task-assignment-rules")
    @ResponseStatus(HttpStatus.CREATED)
    RuleView createRule(@Valid @RequestBody RuleInput input) {
        return assignment.createRule(input);
    }

    @Operation(operationId = "updateTaskAssignmentRule", summary = "Change an auto-assignment rule (task:assign)")
    @PutMapping(ApiPaths.V1 + "/settings/task-assignment-rules/{id}")
    RuleView updateRule(@PathVariable UUID id, @Valid @RequestBody RuleInput input) {
        return assignment.updateRule(id, input);
    }

    @Operation(operationId = "deleteTaskAssignmentRule", summary = "Delete an auto-assignment rule (task:assign)")
    @DeleteMapping(ApiPaths.V1 + "/settings/task-assignment-rules/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteRule(@PathVariable UUID id) {
        assignment.deleteRule(id);
    }

    @Operation(operationId = "listWorkflows", summary = "Status machines and their actions (read-only)")
    @GetMapping(ApiPaths.V1 + "/workflows")
    List<WorkflowView> workflows() {
        if (!Caller.isStaff()) {
            throw Caller.forbidden();
        }
        return engine.definitions().values().stream().map(WorkflowController::view).toList();
    }

    private static WorkflowView view(Definition definition) {
        return new WorkflowView(definition.code(), definition.name(), definition.recordType(),
                definition.statuses().stream().map(status -> new StatusView(status.code(), status.name())).toList(),
                definition.actions().stream().map(WorkflowController::view).toList());
    }

    private static ActionView view(Action action) {
        var task = action.opensTask();
        return new ActionView(action.code(), action.name(), action.from(), action.to(), action.by().name(),
                action.permission(), action.reasonRequired(), action.gates(),
                task == null ? null : new TaskSpecView(task.title(), task.permission(), task.dueIn().toHours(),
                        task.escalateTo()));
    }

    @Schema(requiredProperties = {"code", "name", "recordType", "statuses", "actions"})
    record WorkflowView(String code, String name, String recordType, List<StatusView> statuses,
            List<ActionView> actions) {
    }

    @Schema(requiredProperties = {"code", "name"})
    record StatusView(String code, String name) {
    }

    @Schema(requiredProperties = {"code", "name", "from", "to", "by", "reasonRequired", "gates"})
    record ActionView(String code, String name, List<String> from, String to, String by, String permission,
            boolean reasonRequired, List<String> gates, TaskSpecView opensTask) {
    }

    @Schema(requiredProperties = {"title", "permission", "dueInHours", "escalateTo"})
    record TaskSpecView(String title, String permission, long dueInHours, List<String> escalateTo) {
    }
}

package com.efactory.hub.workflow.internal;

import com.efactory.hub.iam.Audience;
import com.efactory.hub.iam.Caller;
import com.efactory.hub.iam.RoleCatalogue;
import com.efactory.hub.shared.persistence.Ids;
import com.efactory.hub.shared.security.CurrentActor;
import com.efactory.hub.shared.web.BusinessException;
import com.efactory.hub.workflow.Gate;
import com.efactory.hub.workflow.GateResult;
import com.efactory.hub.workflow.RecordRef;
import com.efactory.hub.workflow.WorkflowEngine;
import com.efactory.hub.workflow.internal.WorkflowProperties.Action;
import com.efactory.hub.workflow.internal.WorkflowProperties.Actor;
import com.efactory.hub.workflow.internal.WorkflowProperties.Definition;
import com.efactory.hub.workflow.internal.WorkflowProperties.Status;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/** The workflow engine (ST-02.1, ST-02.2) over the definitions in {@code workflows.yml}. */
@Service
class DefaultWorkflowEngine implements WorkflowEngine, SmartInitializingSingleton {

    private final Map<String, Definition> definitions;
    private final ObjectProvider<Gate> gateBeans;
    private final RoleCatalogue catalogue;
    private final TaskRepository tasks;
    private final TaskAssignmentService assignment;
    private final JdbcTemplate jdbc;
    private Map<String, Gate> gates = Map.of();

    DefaultWorkflowEngine(WorkflowProperties properties, ObjectProvider<Gate> gateBeans, RoleCatalogue catalogue,
            TaskRepository tasks, TaskAssignmentService assignment, JdbcTemplate jdbc) {
        Map<String, Definition> byCode = new LinkedHashMap<>();
        properties.definitions().forEach(definition -> {
            if (byCode.putIfAbsent(definition.code(), definition) != null) {
                throw new IllegalStateException("workflows.yml: duplicate workflow " + definition.code());
            }
        });
        this.definitions = Map.copyOf(byCode);
        this.gateBeans = gateBeans;
        this.catalogue = catalogue;
        this.tasks = tasks;
        this.assignment = assignment;
        this.jdbc = jdbc;
    }

    /** Refuses to start if a definition is inconsistent (ST-02.1: definitions are checked, not trusted). */
    @Override
    public void afterSingletonsInstantiated() {
        Map<String, Gate> byName = new HashMap<>();
        gateBeans.orderedStream().forEach(gate -> {
            if (byName.putIfAbsent(gate.name(), gate) != null) {
                throw new IllegalStateException("Two gates are named " + gate.name());
            }
        });
        this.gates = Map.copyOf(byName);
        Set<String> permissions = catalogue.all().stream().flatMap(role -> role.permissions().stream())
                .collect(Collectors.toSet());
        for (Definition definition : definitions.values()) {
            Set<String> statuses = new HashSet<>();
            definition.statuses().forEach(status -> {
                if (!statuses.add(status.code())) {
                    fail(definition, "duplicate status " + status.code());
                }
            });
            Set<String> actions = new HashSet<>();
            for (Action action : definition.actions()) {
                if (!actions.add(action.code())) {
                    fail(definition, "duplicate action " + action.code());
                }
                if (action.from().isEmpty() || !statuses.containsAll(action.from())
                        || !statuses.contains(action.to())) {
                    fail(definition, "action " + action.code() + " names an unknown status");
                }
                if (action.by() == null) {
                    fail(definition, "action " + action.code() + " has no 'by'");
                }
                if (action.by() != Actor.SYSTEM && !permissions.contains(action.permission())) {
                    fail(definition, "action " + action.code() + " needs a permission from roles.yml");
                }
                action.gates().stream().filter(gate -> !gates.containsKey(gate)).findFirst()
                        .ifPresent(gate -> fail(definition, "action " + action.code() + " names unknown gate " + gate));
                if (action.opensTask() != null) {
                    var task = action.opensTask();
                    if (task.code() == null || task.title() == null || task.dueIn() == null
                            || !permissions.contains(task.permission())) {
                        fail(definition, "task of action " + action.code() + " needs code, title, due-in and a "
                                + "permission from roles.yml");
                    }
                    task.escalateTo().stream().filter(role -> !catalogue.exists(role)).findFirst()
                            .ifPresent(role -> fail(definition, "task escalates to unknown role " + role));
                }
            }
        }
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public String perform(String workflow, String actionCode, RecordRef record, String currentStatus,
            String reason) {
        Definition definition = definition(workflow);
        Action action = action(definition, actionCode);
        if (action.by() == Actor.SYSTEM) {
            throw new IllegalStateException(actionCode + " is a SYSTEM action; use performAsSystem");
        }
        if (!mayPerform(definition, action, record)) {
            throw Caller.forbidden();
        }
        return apply(definition, action, record, currentStatus, reason, Caller.requireUserId());
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public String performAsSystem(String workflow, String actionCode, RecordRef record, String currentStatus,
            String reason) {
        Definition definition = definition(workflow);
        Action action = action(definition, actionCode);
        if (action.by() != Actor.SYSTEM) {
            throw new IllegalStateException(actionCode + " is not a SYSTEM action");
        }
        return apply(definition, action, record, currentStatus, reason, null);
    }

    @Override
    public List<String> availableActions(String workflow, RecordRef record, String currentStatus) {
        Definition definition = definition(workflow);
        return definition.actions().stream()
                .filter(action -> action.by() != Actor.SYSTEM)
                .filter(action -> action.from().contains(currentStatus))
                .filter(action -> mayPerform(definition, action, record))
                .map(Action::code)
                .toList();
    }

    @Override
    public String statusName(String workflow, String status) {
        return definition(workflow).statuses().stream().filter(candidate -> candidate.code().equals(status))
                .map(Status::name).findFirst().orElse(status);
    }

    @Override
    public void requireGate(String gate, UUID recordId) {
        GateResult result = checkGate(gate, recordId);
        if (!result.passed()) {
            throw gateFailed(result);
        }
    }

    @Override
    public GateResult checkGate(String gate, UUID recordId) {
        Gate found = gates.get(gate);
        if (found == null) {
            throw new IllegalArgumentException("Unknown gate " + gate);
        }
        return found.check(recordId);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void openTask(String workflow, RecordRef record, String taskCode, String title, String permission,
            Duration dueIn, List<String> escalateTo) {
        definition(workflow);
        boolean alreadyOpen = tasks.findOpenForRecord(record.id()).stream()
                .anyMatch(task -> task.getTaskCode().equals(taskCode));
        if (!alreadyOpen) {
            Task task = tasks.save(new Task(workflow, taskCode, record.id(), record.tenantId(), record.label(),
                    record.link(), title, permission, String.join(",", escalateTo), Instant.now().plus(dueIn)));
            assignment.autoAssign(task, null);
        }
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void closeTasks(UUID recordId, String taskCode, String outcome) {
        Instant now = Instant.now();
        UUID actor = CurrentActor.userId().orElse(null);
        tasks.findOpenForRecord(recordId).stream().filter(task -> task.getTaskCode().equals(taskCode))
                .forEach(task -> task.close(outcome, actor, now));
    }

    Map<String, Definition> definitions() {
        return definitions;
    }

    private String apply(Definition definition, Action action, RecordRef record, String currentStatus,
            String reason, UUID actorId) {
        if (!action.from().contains(currentStatus)) {
            throw new BusinessException("ACTION_NOT_ALLOWED", HttpStatus.CONFLICT, "\"" + action.name()
                    + "\" is not possible while the status is " + statusName(definition.code(), currentStatus));
        }
        String cleanReason = reason == null || reason.isBlank() ? null : reason.trim();
        if (action.reasonRequired() && cleanReason == null) {
            throw new BusinessException("REASON_REQUIRED", HttpStatus.BAD_REQUEST, "Give a reason");
        }
        for (String gate : action.gates()) {
            requireGate(gate, record.id());
        }
        Instant now = Instant.now();
        jdbc.update("""
                        insert into wf.transition_log (id, workflow, action, record_id, tenant_id, from_status,
                          to_status, reason, actor_type, actor_id, occurred_at)
                        values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                Ids.newId(), definition.code(), action.code(), record.id(), record.tenantId(), currentStatus,
                action.to(), cleanReason, actorId == null ? "SYSTEM" : "USER", actorId, Timestamp.from(now));
        List<Task> closing = tasks.findOpenForRecord(record.id());
        closing.forEach(task -> task.close(action.code(), actorId, now));
        if (action.opensTask() != null) {
            var spec = action.opensTask();
            Task task = tasks.save(new Task(definition.code(), spec.code(), record.id(), record.tenantId(),
                    record.label(), record.link(), spec.title(), spec.permission(),
                    String.join(",", spec.escalateTo()), now.plus(spec.dueIn())));
            UUID previous = closing.stream().map(Task::getAssigneeId).filter(Objects::nonNull)
                    .findFirst().orElse(null);
            assignment.autoAssign(task, previous);
        }
        return action.to();
    }

    private boolean mayPerform(Definition definition, Action action, RecordRef record) {
        if (!Caller.hasPermission(action.permission())) {
            return false;
        }
        return switch (action.by()) {
            case STAFF -> Caller.isStaff();
            case COMPANY -> {
                Audience audience = definition.audience();
                UUID tenant = audience == null ? null : Caller.tenantOf(audience);
                yield tenant != null && tenant.equals(record.tenantId());
            }
            case SYSTEM -> false;
        };
    }

    private Definition definition(String workflow) {
        Definition definition = definitions.get(workflow);
        if (definition == null) {
            throw new IllegalArgumentException("Unknown workflow " + workflow);
        }
        return definition;
    }

    private static Action action(Definition definition, String code) {
        return definition.actions().stream().filter(action -> action.code().equals(code)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown action " + code + " in "
                        + definition.code()));
    }

    static BusinessException gateFailed(GateResult result) {
        Map<String, Object> extra = result.missing().isEmpty() ? Map.of() : Map.of("missing", result.missing());
        return new BusinessException(result.code(), HttpStatus.CONFLICT, result.message(), extra);
    }

    private static void fail(Definition definition, String problem) {
        throw new IllegalStateException("workflows.yml, " + definition.code() + ": " + problem);
    }
}

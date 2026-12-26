package com.efactory.hub.workflow.internal;

import com.efactory.hub.iam.Caller;
import com.efactory.hub.iam.Permissions;
import com.efactory.hub.iam.UserDirectory;
import com.efactory.hub.iam.UserDirectory.StaffMember;
import com.efactory.hub.notification.EmailMessage;
import com.efactory.hub.notification.NotificationSender;
import com.efactory.hub.reporting.AuditTrail;
import com.efactory.hub.shared.persistence.AfterCommit;
import com.efactory.hub.shared.web.BusinessException;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Who works on a task (D-73). Admins with task:assign give any open task to a member of staff whose roles
 * cover it, and keep the rules that do this automatically: a new task on a record whose number matches a
 * rule's pattern goes to the rule's assignee with the fewest open tasks.
 */
@Service
class TaskAssignmentService {

    static final String TAKEN = "TAKEN";
    static final String ASSIGNED = "ASSIGNED";
    static final String RULE = "RULE";

    private final TaskRepository tasks;
    private final TaskAssignmentRuleRepository rules;
    private final UserDirectory directory;
    private final NotificationSender notifications;
    private final AuditTrail audit;
    private final String appBaseUrl;

    TaskAssignmentService(TaskRepository tasks, TaskAssignmentRuleRepository rules, UserDirectory directory,
            NotificationSender notifications, AuditTrail audit,
            @Value("${factoryhub.iam.policy.app-base-url:}") String appBaseUrl) {
        this.tasks = tasks;
        this.rules = rules;
        this.directory = directory;
        this.notifications = notifications;
        this.audit = audit;
        this.appBaseUrl = appBaseUrl;
    }

    // ---- automatic ----------------------------------------------------------------------------------

    /**
     * Gives a new, unassigned task to the assignee of the most specific active rule matching its record.
     * Only active staff whose roles grant the task's permission qualify; if none does, the task stays open
     * for anyone to take. The record's previous assignee keeps it if the rule names them and they qualify,
     * so one person follows a record through its steps.
     */
    void autoAssign(Task task, UUID previousAssignee) {
        if (task.getAssigneeId() != null) {
            return;
        }
        Optional<TaskAssignmentRule> rule = rules.findByActiveTrueOrderByCreatedAtAsc().stream()
                .filter(candidate -> candidate.matches(task.getRecordLabel()))
                .max(Comparator.comparingInt(TaskAssignmentRule::specificity));
        if (rule.isEmpty()) {
            return;
        }
        Map<UUID, StaffMember> staff = staffById();
        List<UUID> eligible = rule.get().getAssignees().stream()
                .filter(id -> staff.containsKey(id) && staff.get(id).permissions().contains(task.getPermission()))
                .toList();
        if (eligible.isEmpty()) {
            return;
        }
        UUID chosen;
        if (previousAssignee != null && eligible.contains(previousAssignee)) {
            chosen = previousAssignee;
        } else {
            Map<UUID, Long> load = openTaskCounts(eligible);
            chosen = eligible.stream().min(Comparator.comparingLong(id -> load.getOrDefault(id, 0L))).orElseThrow();
        }
        task.assign(chosen, RULE, null, Instant.now());
        tellAssignee(task, staff.get(chosen), "Assigned to you by the rule " + rule.get().getPattern());
    }

    // ---- by hand ------------------------------------------------------------------------------------

    /** Staff who could be given tasks, with the permissions that decide which tasks they may get. */
    @Transactional(readOnly = true)
    public List<AssignableStaffView> assignableStaff() {
        requireAssigner();
        return directory.activeStaff().stream()
                .map(member -> new AssignableStaffView(member.userId(), member.displayName(),
                        member.permissions().stream().sorted().toList()))
                .toList();
    }

    /** Assigns an open task to a member of staff, or clears its assignee when {@code userId} is null. */
    @Transactional
    public Task assign(UUID taskId, UUID userId) {
        requireAssigner();
        Task task = tasks.findById(taskId)
                .orElseThrow(() -> new BusinessException("TASK_NOT_FOUND", HttpStatus.NOT_FOUND, "Task not found"));
        if (!task.isOpen()) {
            throw new BusinessException("TASK_CLOSED", HttpStatus.CONFLICT, "This task is already done");
        }
        Map<String, Object> before = assignmentView(task);
        UUID me = Caller.requireUserId();
        if (userId == null) {
            task.assign(null, null, null, null);
        } else {
            StaffMember member = staffById().get(userId);
            if (member == null) {
                throw new BusinessException("ASSIGNEE_NOT_STAFF", HttpStatus.BAD_REQUEST,
                        "Tasks can only be assigned to active factoryHub staff");
            }
            if (!member.permissions().contains(task.getPermission())) {
                throw new BusinessException("ASSIGNEE_NOT_ALLOWED", HttpStatus.BAD_REQUEST,
                        member.displayName() + "'s roles do not cover this task (it needs " + task.getPermission()
                                + ")");
            }
            task.assign(userId, ASSIGNED, me, Instant.now());
            if (!userId.equals(me)) {
                String by = directory.find(me).map(UserDirectory.Contact::displayName).orElse("an admin");
                tellAssignee(task, member, "Assigned to you by " + by);
            }
        }
        audit.record("TASK_ASSIGNED", "task", task.getId(), null, before, assignmentView(task));
        return task;
    }

    // ---- rules --------------------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public List<RuleView> listRules() {
        requireAssigner();
        Map<UUID, StaffMember> staff = staffById();
        return rules.findAllByOrderByPatternAsc().stream().map(rule -> view(rule, staff)).toList();
    }

    @Transactional
    public RuleView createRule(RuleInput input) {
        requireAssigner();
        String pattern = checkedPattern(input.pattern(), null);
        List<UUID> assignees = checkedAssignees(input.assignees());
        TaskAssignmentRule rule = rules.save(new TaskAssignmentRule(pattern, blankToNull(input.description()),
                input.active(), assignees));
        audit.record("TASK_RULE_CREATED", "task_assignment_rule", rule.getId(), null, null, rule.auditView());
        return view(rule, staffById());
    }

    @Transactional
    public RuleView updateRule(UUID id, RuleInput input) {
        requireAssigner();
        TaskAssignmentRule rule = rule(id);
        Map<String, Object> before = rule.auditView();
        String pattern = checkedPattern(input.pattern(), id);
        rule.update(pattern, blankToNull(input.description()), input.active(), checkedAssignees(input.assignees()));
        audit.record("TASK_RULE_CHANGED", "task_assignment_rule", rule.getId(), null, before, rule.auditView());
        return view(rule, staffById());
    }

    @Transactional
    public void deleteRule(UUID id) {
        requireAssigner();
        TaskAssignmentRule rule = rule(id);
        audit.record("TASK_RULE_DELETED", "task_assignment_rule", rule.getId(), null, rule.auditView(), null);
        rules.delete(rule);
    }

    // ---- helpers ------------------------------------------------------------------------------------

    private static void requireAssigner() {
        if (!Caller.isStaff()) {
            throw Caller.forbidden();
        }
        Caller.requirePermission(Permissions.TASK_ASSIGN);
    }

    private TaskAssignmentRule rule(UUID id) {
        return rules.findById(id).orElseThrow(() -> new BusinessException("RULE_NOT_FOUND", HttpStatus.NOT_FOUND,
                "Assignment rule not found"));
    }

    private String checkedPattern(String raw, UUID ruleId) {
        String pattern = raw == null ? "" : raw.trim().toUpperCase().replaceAll("\\*+", "*");
        if (!pattern.matches("[A-Z0-9*-]+") || pattern.replace("*", "").isEmpty()) {
            throw new BusinessException("INVALID_PATTERN", HttpStatus.BAD_REQUEST,
                    "Use a record number with * for the varying part, for example LEAD-ENQ-*");
        }
        rules.findByPattern(pattern).filter(other -> !other.getId().equals(ruleId)).ifPresent(other -> {
            throw new BusinessException("PATTERN_EXISTS", HttpStatus.CONFLICT,
                    "There is already a rule for " + pattern + "; change that one instead");
        });
        return pattern;
    }

    private List<UUID> checkedAssignees(List<UUID> requested) {
        List<UUID> assignees = List.copyOf(new LinkedHashSet<>(requested));
        Map<UUID, StaffMember> staff = staffById();
        if (assignees.stream().anyMatch(id -> !staff.containsKey(id))) {
            throw new BusinessException("ASSIGNEE_NOT_STAFF", HttpStatus.BAD_REQUEST,
                    "Choose active factoryHub staff only");
        }
        return assignees;
    }

    private Map<UUID, StaffMember> staffById() {
        return directory.activeStaff().stream().collect(Collectors.toMap(StaffMember::userId, Function.identity()));
    }

    private Map<UUID, Long> openTaskCounts(List<UUID> users) {
        Map<UUID, Long> counts = new HashMap<>();
        for (Object[] row : tasks.countOpenByAssignee(users)) {
            counts.put((UUID) row[0], (Long) row[1]);
        }
        return counts;
    }

    private void tellAssignee(Task task, StaffMember member, String how) {
        String body = """
                %s

                %s: %s
                Due: %s
                %s
                """.formatted(how, task.getTitle(), task.getRecordLabel(), task.getDueAt(),
                task.getLink() == null ? "" : appBaseUrl + task.getLink());
        EmailMessage message = new EmailMessage(member.email(), "Task for you: " + task.getTitle(), body);
        AfterCommit.run(() -> notifications.send(message));
    }

    private RuleView view(TaskAssignmentRule rule, Map<UUID, StaffMember> staff) {
        return new RuleView(rule.getId(), rule.getPattern(), rule.getDescription(), rule.isActive(),
                rule.getAssignees().stream().map(id -> new RuleAssigneeView(id,
                        Optional.ofNullable(staff.get(id)).map(StaffMember::displayName)
                                .or(() -> directory.find(id).map(UserDirectory.Contact::displayName))
                                .orElse("Unknown user"),
                        staff.containsKey(id))).toList());
    }

    private static Map<String, Object> assignmentView(Task task) {
        Map<String, Object> view = new HashMap<>();
        view.put("assigneeId", task.getAssigneeId());
        view.put("assignedHow", task.getAssignedHow());
        return view;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    @Schema(requiredProperties = {"userId", "displayName", "permissions"})
    record AssignableStaffView(UUID userId, String displayName, List<String> permissions) {
    }

    @Schema(requiredProperties = {"id", "pattern", "active", "assignees"})
    record RuleView(UUID id, String pattern, String description, boolean active, List<RuleAssigneeView> assignees) {
    }

    /** {@code active} is false for a user who has since been deactivated or lost staff access: skipped. */
    @Schema(requiredProperties = {"userId", "displayName", "active"})
    record RuleAssigneeView(UUID userId, String displayName, boolean active) {
    }

    @Schema(requiredProperties = {"pattern", "active", "assignees"})
    record RuleInput(@NotBlank @Size(max = 60) String pattern, @Size(max = 200) String description, boolean active,
            @NotNull @NotEmpty @Size(max = 20) List<UUID> assignees) {
    }

    @Schema(description = "Leave userId empty to clear the assignee")
    record AssignTaskInput(UUID userId) {
    }
}

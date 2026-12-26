package com.efactory.hub.workflow.internal;

import com.efactory.hub.iam.Caller;
import com.efactory.hub.iam.UserDirectory;
import com.efactory.hub.notification.EmailMessage;
import com.efactory.hub.notification.NotificationSender;
import com.efactory.hub.shared.persistence.AfterCommit;
import com.efactory.hub.shared.web.BusinessException;
import io.swagger.v3.oas.annotations.media.Schema;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * The back office task inbox (ST-02.3). Staff see the tasks their permissions cover, take one to show
 * others they are on it, and the task closes by itself when the record moves on. Overdue tasks are
 * escalated once, by email to the roles the action names.
 */
@Service
class TaskService {

    private final TaskRepository tasks;
    private final UserDirectory directory;
    private final NotificationSender notifications;
    private final String appBaseUrl;

    TaskService(TaskRepository tasks, UserDirectory directory, NotificationSender notifications,
            @Value("${factoryhub.iam.policy.app-base-url:}") String appBaseUrl) {
        this.tasks = tasks;
        this.directory = directory;
        this.notifications = notifications;
        this.appBaseUrl = appBaseUrl;
    }

    @Transactional(readOnly = true)
    public List<TaskView> inbox(String view) {
        if (!Caller.isStaff()) {
            throw Caller.forbidden();
        }
        Set<String> permissions = Caller.permissions();
        if (permissions.isEmpty()) {
            return List.of();
        }
        UUID me = Caller.requireUserId();
        List<Task> found = switch (view == null ? "open" : view) {
            case "mine" -> tasks.findOpenWithPermissionIn(permissions).stream()
                    .filter(task -> me.equals(task.getAssigneeId())).toList();
            case "done" -> tasks.findRecentlyDone(permissions, Instant.now().minus(Duration.ofDays(30)));
            default -> tasks.findOpenWithPermissionIn(permissions);
        };
        Instant now = Instant.now();
        return found.stream().map(task -> view(task, now)).toList();
    }

    @Transactional
    public TaskView take(UUID taskId) {
        Task task = visibleOpenTask(taskId);
        UUID me = Caller.requireUserId();
        task.assign(me, TaskAssignmentService.TAKEN, me, Instant.now());
        return view(task, Instant.now());
    }

    @Transactional
    public TaskView release(UUID taskId) {
        Task task = visibleOpenTask(taskId);
        task.assign(null, null, null, null);
        return view(task, Instant.now());
    }

    /** Escalates each overdue task once (ST-02.3). Safe to run on several instances: rows are locked. */
    @Scheduled(fixedDelayString = "${factoryhub.workflow.escalation-check:5m}", initialDelayString = "PT1M")
    @Transactional
    public int escalateOverdue() {
        Instant now = Instant.now();
        List<Task> overdue = tasks.findOverdueNotEscalated(now);
        for (Task task : overdue) {
            task.escalated(now);
            List<String> roles = Arrays.stream(task.getEscalateTo().split(",")).filter(role -> !role.isBlank())
                    .toList();
            String body = """
                    This task is overdue:

                    %s: %s
                    Due: %s
                    Assigned to: %s
                    %s
                    """.formatted(task.getTitle(), task.getRecordLabel(), task.getDueAt(),
                    directory.find(task.getAssigneeId()).map(UserDirectory.Contact::displayName).orElse("nobody"),
                    task.getLink() == null ? "" : appBaseUrl + task.getLink());
            directory.activeWithAnyRole(roles).forEach(contact -> {
                EmailMessage message = new EmailMessage(contact.email(), "Overdue: " + task.getTitle() + " – "
                        + task.getRecordLabel(), body);
                AfterCommit.run(() -> notifications.send(message));
            });
        }
        return overdue.size();
    }

    private Task visibleOpenTask(UUID taskId) {
        Task task = tasks.findById(taskId)
                .filter(found -> Caller.isStaff() && Caller.hasPermission(found.getPermission()))
                .orElseThrow(() -> new BusinessException("TASK_NOT_FOUND", HttpStatus.NOT_FOUND, "Task not found"));
        if (!task.isOpen()) {
            throw new BusinessException("TASK_CLOSED", HttpStatus.CONFLICT, "This task is already done");
        }
        return task;
    }

    TaskView view(Task task) {
        return view(task, Instant.now());
    }

    private TaskView view(Task task, Instant now) {
        String assignee = directory.find(task.getAssigneeId()).map(UserDirectory.Contact::displayName).orElse(null);
        return new TaskView(task.getId(), task.getWorkflow(), task.getTaskCode(), task.getTitle(),
                task.getRecordId(), task.getRecordLabel(), task.getLink(), task.getPermission(), task.getStatus(),
                task.getAssigneeId(), assignee, task.getAssignedHow(), task.getDueAt(), task.isOpen() && task.getDueAt().isBefore(now), task.getEscalatedAt(),
                task.getCreatedAt(), task.getClosedAt(), task.getOutcome());
    }

    /** {@code assignedHow}: TAKEN (by the assignee), ASSIGNED (by an admin) or RULE (auto-assigned, D-73). */
    @Schema(requiredProperties = {"id", "workflow", "taskCode", "title", "recordId", "recordLabel", "permission",
            "status", "dueAt", "overdue", "createdAt"})
    record TaskView(UUID id, String workflow, String taskCode, String title, UUID recordId, String recordLabel,
            String link, String permission, String status, UUID assigneeId, String assigneeName, String assignedHow,
            Instant dueAt, boolean overdue,
            Instant escalatedAt, Instant createdAt, Instant closedAt, String outcome) {
    }
}

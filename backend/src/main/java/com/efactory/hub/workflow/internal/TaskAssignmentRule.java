package com.efactory.hub.workflow.internal;

import com.efactory.hub.shared.persistence.AuditedEntity;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Sends new tasks on records whose number matches {@link #pattern} to one of {@link #assignees} (D-73).
 * The pattern is a record number with {@code *} for any characters, for example {@code LEAD-ENQ-*}.
 */
@Entity
@Table(name = "task_assignment_rule", schema = "wf")
class TaskAssignmentRule extends AuditedEntity {

    @Column(nullable = false)
    private String pattern;

    private String description;

    @Column(nullable = false)
    private boolean active;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "task_assignment_rule_assignee", schema = "wf",
            joinColumns = @JoinColumn(name = "rule_id"))
    @OrderColumn(name = "position")
    @Column(name = "user_id", nullable = false)
    private List<UUID> assignees = new ArrayList<>();

    protected TaskAssignmentRule() {
    }

    TaskAssignmentRule(String pattern, String description, boolean active, List<UUID> assignees) {
        update(pattern, description, active, assignees);
    }

    void update(String pattern, String description, boolean active, List<UUID> assignees) {
        this.pattern = pattern;
        this.description = description;
        this.active = active;
        this.assignees.clear();
        this.assignees.addAll(assignees);
    }

    /** True if any part of the record label (parts are separated by " · ") matches the pattern. */
    boolean matches(String recordLabel) {
        if (recordLabel == null) {
            return false;
        }
        Pattern regex = regex(pattern);
        for (String part : recordLabel.split(" · ")) {
            if (regex.matcher(part.trim().toUpperCase()).matches()) {
                return true;
            }
        }
        return false;
    }

    /** More literal characters means a more specific rule: LEAD-ENQ-* beats LEAD-*. */
    int specificity() {
        return pattern.replace("*", "").length();
    }

    static Pattern regex(String pattern) {
        return Pattern.compile(Arrays.stream(pattern.split("\\*", -1)).map(Pattern::quote)
                .collect(Collectors.joining(".*")));
    }

    Map<String, Object> auditView() {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("pattern", pattern);
        view.put("description", description);
        view.put("active", active);
        view.put("assignees", List.copyOf(assignees));
        return view;
    }

    String getPattern() {
        return pattern;
    }

    String getDescription() {
        return description;
    }

    boolean isActive() {
        return active;
    }

    List<UUID> getAssignees() {
        return List.copyOf(assignees);
    }
}

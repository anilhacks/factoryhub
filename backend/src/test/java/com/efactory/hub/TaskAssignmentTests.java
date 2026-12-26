package com.efactory.hub;

import com.efactory.hub.workflow.RecordRef;
import com.efactory.hub.workflow.WorkflowEngine;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Admins assign tasks by hand and keep the rules that assign new tasks by record number (D-73). */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"local", "test"})
class TaskAssignmentTests {

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    WorkflowEngine workflow;

    @Autowired
    TransactionTemplate transactions;

    @AfterEach
    void removeRules() {
        jdbc.update("delete from wf.task_assignment_rule where pattern like 'ZZT%'");
    }

    @Test
    void rulesSendNewTasksToTheLeastLoadedQualifiedStaffAndAdminsCanReassign() throws Exception {
        UUID asha = staffUser("Asha Rao", "FACTORY_HUB_SALES");
        UUID bala = staffUser("Bala Iyer", "FACTORY_HUB_SALES");
        UUID esha = staffUser("Esha Nair", "FACTORY_HUB_ENGINEER"); // no kyc:review
        RequestPostProcessor admin = FileUploadTests.TestUsers.staff(UUID.randomUUID(), "FACTORY_HUB_ADMIN",
                "task:assign");
        RequestPostProcessor sales = FileUploadTests.TestUsers.staff(asha, "FACTORY_HUB_SALES", "kyc:review");

        // Only task:assign may see or keep the rules.
        mvc.perform(get("/api/v1/settings/task-assignment-rules").with(sales)).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/settings/task-assignment-rules").with(admin).contentType(MediaType.APPLICATION_JSON)
                        .content(rule("zzt-enq-*", asha, bala, esha)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.pattern").value("ZZT-ENQ-*"))
                .andExpect(jsonPath("$.assignees[*].displayName", contains("Asha Rao", "Bala Iyer", "Esha Nair")));
        mvc.perform(post("/api/v1/settings/task-assignment-rules").with(admin).contentType(MediaType.APPLICATION_JSON)
                        .content(rule("ZZT-*", asha)))
                .andExpect(status().isCreated());
        mvc.perform(post("/api/v1/settings/task-assignment-rules").with(admin).contentType(MediaType.APPLICATION_JSON)
                        .content(rule("ZZT-ENQ-*", asha)))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PATTERN_EXISTS"));
        mvc.perform(post("/api/v1/settings/task-assignment-rules").with(admin).contentType(MediaType.APPLICATION_JSON)
                        .content(rule("ZZT ENQ", asha)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_PATTERN"));

        // Asha already has more open work, Esha's roles don't cover KYC review: the task goes to Bala.
        openTask("ZZT-ENQ-000001 · Load Ltd");
        jdbc.update("update wf.task set assignee_id = ? where record_label = 'ZZT-ENQ-000001 · Load Ltd'", asha);
        UUID first = openTask("ZZT-ENQ-000002 · First Ltd");
        assertThat(assignee(first)).isEqualTo(bala);
        assertThat(jdbc.queryForObject("select assigned_how from wf.task where id = ?", String.class, first))
                .isEqualTo("RULE");
        // The more specific rule wins over ZZT-*; any other ZZT number falls to ZZT-*.
        assertThat(assignee(openTask("ZZT-SGN-000001 · Other Ltd"))).isEqualTo(asha);
        // No rule matches: nobody is assigned.
        assertThat(assignee(openTask("NOMATCH-000001 · Free Ltd"))).isNull();

        // An admin reassigns by hand, but only to someone whose roles cover the task.
        mvc.perform(post("/api/v1/tasks/" + first + "/assign").with(admin).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userId\":\"" + esha + "\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("ASSIGNEE_NOT_ALLOWED"));
        mvc.perform(post("/api/v1/tasks/" + first + "/assign").with(admin).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userId\":\"" + asha + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.assigneeName").value("Asha Rao"))
                .andExpect(jsonPath("$.assignedHow").value("ASSIGNED"));
        mvc.perform(post("/api/v1/tasks/" + first + "/assign").with(sales).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userId\":\"" + bala + "\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/tasks/" + first + "/assign").with(admin).contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.assigneeId").doesNotExist());
        assertThat(jdbc.queryForObject("select count(*) from audit_log.audit_entry where action = 'TASK_ASSIGNED'"
                + " and record_id = ?", Integer.class, first.toString())).isEqualTo(2);

        // Rules can be deleted.
        String id = jdbc.queryForObject("select id from wf.task_assignment_rule where pattern = 'ZZT-*'",
                String.class);
        mvc.perform(delete("/api/v1/settings/task-assignment-rules/" + id).with(admin))
                .andExpect(status().isNoContent());
        assertThat(assignee(openTask("ZZT-SGN-000002 · Later Ltd"))).isNull();
    }

    private UUID openTask(String label) {
        UUID recordId = UUID.randomUUID();
        transactions.executeWithoutResult(status -> workflow.openTask("customer-onboarding",
                new RecordRef(recordId, null, label, null), "kyc-review", "Review KYC", "kyc:review",
                Duration.ofDays(1), List.of()));
        return jdbc.queryForObject("select id from wf.task where record_id = ?", UUID.class, recordId);
    }

    private UUID assignee(UUID taskId) {
        return jdbc.queryForObject("select assignee_id from wf.task where id = ?", UUID.class, taskId);
    }

    private static String rule(String pattern, UUID... assignees) {
        StringBuilder ids = new StringBuilder();
        for (UUID id : assignees) {
            ids.append(ids.isEmpty() ? "" : ",").append('"').append(id).append('"');
        }
        return "{\"pattern\":\"" + pattern + "\",\"active\":true,\"assignees\":[" + ids + "]}";
    }

    private UUID staffUser(String name, String role) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into iam.user_account (id, email, display_name, audience, status, created_at, updated_at, version)
                values (?, ?, ?, 'FACTORY_HUB', 'ACTIVE', now(), now(), 0)""", id,
                "staff" + id.toString().substring(0, 8) + "@example.com", name);
        jdbc.update("insert into iam.user_role (user_id, role_code, granted_at) values (?, ?, now())", id, role);
        return id;
    }
}

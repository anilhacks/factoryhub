package com.efactory.hub.workflow.internal;

import com.efactory.hub.notification.internal.EmailChannel;
import com.efactory.hub.notification.internal.FakeChannels.FakeEmailChannel;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Overdue tasks are escalated once, by email to the roles the action names (ST-02.3). */
@SpringBootTest
@ActiveProfiles({"local", "test"})
class TaskEscalationTests {

    @Autowired
    TaskService taskService;

    @Autowired
    TaskRepository tasks;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    EmailChannel emailChannel;

    @Test
    void anOverdueTaskIsEscalatedOnceToTheNamedRole() {
        UUID adminId = UUID.randomUUID();
        String adminEmail = "admin" + adminId.toString().substring(0, 8) + "@example.com";
        jdbc.update("""
                insert into iam.user_account (id, email, display_name, audience, status, created_at, updated_at, version)
                values (?, ?, 'Escalation Admin', 'FACTORY_HUB', 'ACTIVE', now(), now(), 0)""", adminId, adminEmail);
        jdbc.update("insert into iam.user_role (user_id, role_code, granted_at) values (?, 'FACTORY_HUB_ADMIN', now())",
                adminId);
        Task overdue = tasks.save(new Task("customer-onboarding", "kyc-review", UUID.randomUUID(), null,
                "LEAD-999999 · Overdue Test Ltd", "/backoffice/customers/x", "Review KYC", "kyc:review",
                "FACTORY_HUB_ADMIN", Instant.now().minus(Duration.ofHours(1))));
        Task notDue = tasks.save(new Task("customer-onboarding", "kyc-review", UUID.randomUUID(), null,
                "LEAD-999998 · Not Due Ltd", null, "Review KYC", "kyc:review", "FACTORY_HUB_ADMIN",
                Instant.now().plus(Duration.ofDays(1))));

        int before = sentTo(adminEmail);
        assertThat(taskService.escalateOverdue()).isGreaterThanOrEqualTo(1);
        assertThat(sentTo(adminEmail)).isEqualTo(before + 1);
        assertThat(tasks.findById(overdue.getId()).orElseThrow().getEscalatedAt()).isNotNull();
        assertThat(tasks.findById(notDue.getId()).orElseThrow().getEscalatedAt()).isNull();

        taskService.escalateOverdue();
        assertThat(sentTo(adminEmail)).as("escalated only once").isEqualTo(before + 1);
    }

    private int sentTo(String email) {
        return (int) ((FakeEmailChannel) emailChannel).sent().stream()
                .filter(message -> message.to().equalsIgnoreCase(email) && message.subject().startsWith("Overdue"))
                .count();
    }
}

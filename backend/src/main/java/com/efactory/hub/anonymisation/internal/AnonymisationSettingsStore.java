package com.efactory.hub.anonymisation.internal;

import com.efactory.hub.iam.Caller;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.sql.Timestamp;
import java.time.Instant;

/** Settings of the Anonymisation module (anon.setting); today only whether a second check is required (D-41). */
@Component
class AnonymisationSettingsStore {

    static final String SECOND_CHECK_REQUIRED = "SECOND_CHECK_REQUIRED";

    private final JdbcTemplate jdbc;

    AnonymisationSettingsStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    boolean secondCheckRequired() {
        return jdbc.queryForList("select value from anon.setting where code = ?", String.class,
                SECOND_CHECK_REQUIRED).stream().findFirst().map(value -> !"false".equalsIgnoreCase(value))
                .orElse(true);
    }

    void secondCheckRequired(boolean required) {
        jdbc.update("""
                        insert into anon.setting (code, value, updated_at, updated_by) values (?, ?, ?, ?)
                        on conflict (code) do update set value = excluded.value, updated_at = excluded.updated_at,
                        updated_by = excluded.updated_by""",
                SECOND_CHECK_REQUIRED, Boolean.toString(required), Timestamp.from(Instant.now()),
                Caller.userId().orElse(null));
    }
}

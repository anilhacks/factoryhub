package com.efactory.hub.reporting;

import com.efactory.hub.shared.persistence.Ids;
import com.efactory.hub.shared.security.CurrentActor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

/**
 * Writes the immutable audit trail (FR-RBAC-02, ST-05.1). Call it in the same transaction as the
 * change, so an entry exists exactly when the change does. The table rejects updates and deletes.
 */
@Service
public class AuditTrail {

    private final JdbcTemplate jdbc;
    private final JsonMapper json;

    AuditTrail(JdbcTemplate jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    /**
     * Records one change made by the current user (or anonymously, during sign-up).
     *
     * @param action     what happened, for example {@code CUSTOMER_REGISTERED}, {@code ROLE_GRANTED}
     * @param recordType the kind of record, for example {@code customer}, {@code user_account}
     * @param recordId   the record's ID
     * @param tenantId   customer or vendor the record belongs to, if any
     * @param before     state before the change (null for creation); serialised to JSON
     * @param after      state after the change (null for deletion); serialised to JSON
     */
    @Transactional
    public void record(String action, String recordType, Object recordId, UUID tenantId, Object before, Object after) {
        recordAs(CurrentActor.userId().orElse(null), action, recordType, recordId, tenantId, before, after);
    }

    /** As {@link #record}, naming the actor explicitly (for example the user who just signed up). */
    @Transactional
    public void recordAs(UUID actorId, String action, String recordType, Object recordId, UUID tenantId,
            Object before, Object after) {
        String actorType = actorId != null ? "USER" : "ANONYMOUS";
        jdbc.update("""
                        insert into audit_log.audit_entry
                          (id, occurred_at, actor_type, actor_id, action, record_type, record_id, tenant_id,
                           before_value, after_value, client_ip)
                        values (?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?::jsonb, ?)""",
                Ids.newId(), Timestamp.from(Instant.now()), actorType, actorId, action, recordType,
                String.valueOf(recordId), tenantId, toJson(before), toJson(after),
                CurrentActor.clientIp().orElse(null));
    }

    /** Records an action taken by the platform itself (scheduled jobs, bootstrap). */
    @Transactional
    public void recordSystem(String action, String recordType, Object recordId, UUID tenantId, Object before,
            Object after) {
        jdbc.update("""
                        insert into audit_log.audit_entry
                          (id, occurred_at, actor_type, actor_id, action, record_type, record_id, tenant_id,
                           before_value, after_value, client_ip)
                        values (?, ?, 'SYSTEM', null, ?, ?, ?, ?, ?::jsonb, ?::jsonb, null)""",
                Ids.newId(), Timestamp.from(Instant.now()), action, recordType, String.valueOf(recordId), tenantId,
                toJson(before), toJson(after));
    }

    private String toJson(Object value) {
        return value == null ? null : json.writeValueAsString(value);
    }
}

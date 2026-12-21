-- Immutable audit trail (FR-RBAC-02, NFR-09, ST-05.1). Every change to customer, vendor, drawing,
-- quote, order and payment records, every role assignment and every registration link sent, opened
-- and used writes one row here. Rows can be added, never changed or removed.

CREATE TABLE audit_log.audit_entry
(
    id           UUID        NOT NULL PRIMARY KEY,
    occurred_at  TIMESTAMPTZ NOT NULL,
    actor_type   TEXT        NOT NULL CHECK (actor_type IN ('USER', 'SYSTEM', 'ANONYMOUS')),
    actor_id     UUID,
    action       TEXT        NOT NULL,
    record_type  TEXT        NOT NULL,
    record_id    TEXT        NOT NULL,
    tenant_id    UUID,
    before_value JSONB,
    after_value  JSONB,
    client_ip    TEXT
);

CREATE INDEX audit_entry_by_record ON audit_log.audit_entry (record_type, record_id, occurred_at);
CREATE INDEX audit_entry_by_actor ON audit_log.audit_entry (actor_id, occurred_at);

CREATE FUNCTION audit_log.reject_change() RETURNS TRIGGER
    LANGUAGE plpgsql AS
$$
BEGIN
    RAISE EXCEPTION 'audit_log.audit_entry is append-only';
END
$$;

CREATE TRIGGER audit_entry_no_update_or_delete
    BEFORE UPDATE OR DELETE ON audit_log.audit_entry
    FOR EACH ROW EXECUTE FUNCTION audit_log.reject_change();

CREATE TRIGGER audit_entry_no_truncate
    BEFORE TRUNCATE ON audit_log.audit_entry
    FOR EACH STATEMENT EXECUTE FUNCTION audit_log.reject_change();

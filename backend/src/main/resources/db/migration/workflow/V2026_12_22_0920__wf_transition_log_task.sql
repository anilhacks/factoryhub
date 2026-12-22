-- Workflow engine (ST-02.1 to ST-02.3, D-26). Definitions live in workflows.yml; each record keeps its
-- own status. Every action is logged here, and actions open and close back office tasks.

CREATE TABLE wf.transition_log
(
    id          UUID        NOT NULL PRIMARY KEY,
    workflow    TEXT        NOT NULL,
    action      TEXT        NOT NULL,
    record_id   UUID        NOT NULL,
    tenant_id   UUID,
    from_status TEXT        NOT NULL,
    to_status   TEXT        NOT NULL,
    reason      TEXT,
    actor_type  TEXT        NOT NULL CHECK (actor_type IN ('USER', 'SYSTEM')),
    actor_id    UUID,
    occurred_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX transition_log_by_record ON wf.transition_log (record_id, occurred_at);

CREATE FUNCTION wf.reject_log_change() RETURNS trigger
    LANGUAGE plpgsql AS
$$
BEGIN
    RAISE EXCEPTION 'wf.transition_log is append-only';
END;
$$;

CREATE TRIGGER transition_log_append_only
    BEFORE UPDATE OR DELETE ON wf.transition_log
    FOR EACH ROW EXECUTE FUNCTION wf.reject_log_change();

CREATE TABLE wf.task
(
    id               UUID        NOT NULL PRIMARY KEY,
    workflow         TEXT        NOT NULL,
    task_code        TEXT        NOT NULL,
    record_id        UUID        NOT NULL,
    tenant_id        UUID,
    record_label     TEXT        NOT NULL,
    link             TEXT,
    title            TEXT        NOT NULL,
    permission       TEXT        NOT NULL,
    escalate_to      TEXT        NOT NULL DEFAULT '',
    status           TEXT        NOT NULL CHECK (status IN ('OPEN', 'DONE')),
    assignee_id      UUID,
    due_at           TIMESTAMPTZ NOT NULL,
    escalated_at     TIMESTAMPTZ,
    closed_at        TIMESTAMPTZ,
    closed_by        UUID,
    outcome          TEXT,
    created_at       TIMESTAMPTZ NOT NULL,
    created_by       UUID,
    updated_at       TIMESTAMPTZ NOT NULL,
    updated_by       UUID,
    version          BIGINT      NOT NULL
);

CREATE INDEX task_open_by_permission ON wf.task (permission, due_at) WHERE status = 'OPEN';
CREATE INDEX task_by_record ON wf.task (record_id, status);
CREATE INDEX task_overdue ON wf.task (due_at) WHERE status = 'OPEN' AND escalated_at IS NULL;

-- Auto-assignment of back office tasks (D-73). A rule matches a record number pattern such as LEAD-ENQ-*
-- and names one or more staff; a new task on a matching record goes to the one of them with the fewest
-- open tasks who holds the task's permission. Admins can also assign any open task by hand.

CREATE TABLE wf.task_assignment_rule
(
    id          UUID        NOT NULL PRIMARY KEY,
    pattern     TEXT        NOT NULL CHECK (pattern ~ '^[A-Z0-9*-]+$'),
    description TEXT,
    active      BOOLEAN     NOT NULL DEFAULT TRUE,
    created_at  TIMESTAMPTZ NOT NULL,
    created_by  UUID,
    updated_at  TIMESTAMPTZ NOT NULL,
    updated_by  UUID,
    version     BIGINT      NOT NULL
);

CREATE UNIQUE INDEX task_assignment_rule_pattern ON wf.task_assignment_rule (pattern);

CREATE TABLE wf.task_assignment_rule_assignee
(
    rule_id  UUID NOT NULL REFERENCES wf.task_assignment_rule (id) ON DELETE CASCADE,
    user_id  UUID NOT NULL,
    position INT  NOT NULL,
    PRIMARY KEY (rule_id, position)
);

-- How a task got its assignee: TAKEN (by the person), ASSIGNED (by an admin) or RULE (auto-assigned).
ALTER TABLE wf.task
    ADD COLUMN assigned_by  UUID,
    ADD COLUMN assigned_at  TIMESTAMPTZ,
    ADD COLUMN assigned_how TEXT CHECK (assigned_how IN ('TAKEN', 'ASSIGNED', 'RULE'));

CREATE INDEX task_open_by_assignee ON wf.task (assignee_id) WHERE status = 'OPEN';

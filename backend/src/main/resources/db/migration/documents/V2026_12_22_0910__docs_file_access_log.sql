-- Documents: one row per uploaded file (ST-03.1) and a log of every download link issued (ST-03.2, NFR-03).
-- File bytes live in object storage (D-23); only the bucket and key are kept here.

CREATE TABLE docs.file
(
    id             UUID        NOT NULL PRIMARY KEY,
    purpose        TEXT        NOT NULL,
    tenant_id      UUID,
    bucket         TEXT        NOT NULL,
    object_key     TEXT        NOT NULL UNIQUE,
    file_name      TEXT        NOT NULL,
    content_type   TEXT        NOT NULL,
    size_bytes     BIGINT      NOT NULL CHECK (size_bytes > 0),
    part_size      BIGINT      NOT NULL,
    part_count     INT         NOT NULL,
    upload_id      TEXT,
    status         TEXT        NOT NULL CHECK (status IN ('UPLOADING', 'AVAILABLE', 'REJECTED', 'ABORTED')),
    upload_expires_at TIMESTAMPTZ NOT NULL,
    completed_at   TIMESTAMPTZ,
    rejected_reason TEXT,
    uploaded_by    UUID        NOT NULL,
    created_at     TIMESTAMPTZ NOT NULL,
    created_by     UUID,
    updated_at     TIMESTAMPTZ NOT NULL,
    updated_by     UUID,
    version        BIGINT      NOT NULL
);

CREATE INDEX file_by_tenant ON docs.file (tenant_id, purpose);
CREATE INDEX file_uploading ON docs.file (upload_expires_at) WHERE status = 'UPLOADING';

CREATE TABLE docs.file_access_log
(
    id          UUID        NOT NULL PRIMARY KEY,
    file_id     UUID        NOT NULL REFERENCES docs.file (id),
    user_id     UUID,
    action      TEXT        NOT NULL,
    client_ip   TEXT,
    occurred_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX file_access_log_by_file ON docs.file_access_log (file_id, occurred_at);

-- Append-only, like the audit trail.
CREATE FUNCTION docs.reject_access_log_change() RETURNS trigger
    LANGUAGE plpgsql AS
$$
BEGIN
    RAISE EXCEPTION 'docs.file_access_log is append-only';
END;
$$;

CREATE TRIGGER file_access_log_append_only
    BEFORE UPDATE OR DELETE ON docs.file_access_log
    FOR EACH ROW EXECUTE FUNCTION docs.reject_access_log_change();

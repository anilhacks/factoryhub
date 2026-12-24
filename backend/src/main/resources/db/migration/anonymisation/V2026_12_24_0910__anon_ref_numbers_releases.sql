-- Anonymisation (FR-OR-04, FR-CF-01, FR-CF-03, EP-15, D-41, D-42): the eFactory Ref No. of each RFQ, the
-- anonymised copy (or exclusion) of each original file, and releases with their checklist and second check.

CREATE SEQUENCE anon.ref_number_seq;

-- One Ref No. per RFQ, stable across revisions (ST-15.1). Holds no customer data.
CREATE TABLE anon.ref_number
(
    rfq_id      UUID        NOT NULL PRIMARY KEY,
    ref_no      TEXT        NOT NULL UNIQUE,
    assigned_at TIMESTAMPTZ NOT NULL,
    assigned_by UUID
);

-- What was done with one original file of an RFQ: an anonymised copy made by the server from a PDF or image,
-- a cleaned copy an engineer uploaded, or "not for vendors". Keyed by the original file, so a file carried
-- unchanged into a new part revision keeps its anonymised copy.
CREATE TABLE anon.anonymised_file
(
    id                 UUID        NOT NULL PRIMARY KEY,
    rfq_id             UUID        NOT NULL,
    source_file_id     UUID        NOT NULL,
    method             TEXT        NOT NULL CHECK (method IN ('FLATTENED', 'CLEANED_UPLOAD', 'EXCLUDED')),
    -- In the anonymised bucket; NULL when excluded.
    anonymised_file_id UUID,
    -- Areas used for a FLATTENED copy, normalised to the page (0..1 from the top left): the title block as
    -- "x,y,w,h", masks as "page:x,y,w,h" separated by ";" (page counted from 1).
    title_block        TEXT,
    masks              TEXT,
    excluded_reason    TEXT,
    created_at         TIMESTAMPTZ NOT NULL,
    created_by         UUID,
    updated_at         TIMESTAMPTZ NOT NULL,
    updated_by         UUID,
    version            BIGINT      NOT NULL,
    UNIQUE (rfq_id, source_file_id)
);

-- A release of an RFQ's anonymised files to vendors (ST-15.3): checklist by the preparing engineer, then a
-- second engineer's check when the setting is on. Only a RELEASED release whose files are still the RFQ's
-- current files passes the rfq-drawings-released gate (FR-WF-02).
CREATE TABLE anon.release
(
    id             UUID        NOT NULL PRIMARY KEY,
    rfq_id         UUID        NOT NULL,
    release_no     INT         NOT NULL,
    status         TEXT        NOT NULL CHECK (status IN ('AWAITING_CHECK', 'RELEASED', 'REJECTED', 'WITHDRAWN')),
    -- Checklist item codes the preparing engineer confirmed, comma-separated.
    checklist      TEXT        NOT NULL,
    -- Original file IDs covered (comma-separated), to tell when a later revision makes the release outdated.
    source_file_ids TEXT       NOT NULL,
    prepared_by    UUID        NOT NULL,
    prepared_at    TIMESTAMPTZ NOT NULL,
    checked_by     UUID,
    checked_at     TIMESTAMPTZ,
    check_note     TEXT,
    released_at    TIMESTAMPTZ,
    created_at     TIMESTAMPTZ NOT NULL,
    created_by     UUID,
    updated_at     TIMESTAMPTZ NOT NULL,
    updated_by     UUID,
    version        BIGINT      NOT NULL,
    UNIQUE (rfq_id, release_no)
);

-- Admin settings of the module (FR-CF-03: the second-person check is configurable, on by default).
CREATE TABLE anon.setting
(
    code       TEXT        NOT NULL PRIMARY KEY,
    value      TEXT        NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    updated_by UUID
);

INSERT INTO anon.setting (code, value, updated_at) VALUES ('SECOND_CHECK_REQUIRED', 'true', now());

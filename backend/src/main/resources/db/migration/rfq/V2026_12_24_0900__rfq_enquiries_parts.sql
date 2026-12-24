-- Enquiries and RFQs (FR-OR-01 to FR-OR-03, FR-CO-10, D-43): one row per enquiry, whether a customer raised it
-- in the portal or Sales captured it, with its parts, their revisions (ST-14.4) and the files of each revision.
-- Files themselves live in docs.file (originals bucket); this schema keeps their IDs only.

CREATE TABLE rfq.rfq
(
    id                UUID        NOT NULL PRIMARY KEY,
    -- Given when Sales captures an enquiry or a customer submits a draft (FR-OR-01, D-43).
    lead_number       TEXT UNIQUE,
    source            TEXT        NOT NULL CHECK (source IN ('PORTAL', 'SALES')),
    status            TEXT        NOT NULL,
    -- The customer company; NULL while a Sales enquiry's client has not registered yet.
    customer_id       UUID,
    title             TEXT        NOT NULL,
    requirements      TEXT,
    -- Client details as Sales captured them (FR-OR-01); for portal RFQs, copied from the customer.
    company_name      TEXT        NOT NULL,
    gstin             TEXT,
    contact_name      TEXT,
    contact_email     TEXT,
    contact_mobile    TEXT,
    -- Purchase order, optional at enquiry (O-02, D-39).
    po_number         TEXT,
    po_file_id        UUID,
    sales_owner_id    UUID,
    engineer_user_id  UUID,
    review_due_at     TIMESTAMPTZ,
    submitted_at      TIMESTAMPTZ,
    created_at        TIMESTAMPTZ NOT NULL,
    created_by        UUID,
    updated_at        TIMESTAMPTZ NOT NULL,
    updated_by        UUID,
    version           BIGINT      NOT NULL
);

CREATE INDEX rfq_by_customer ON rfq.rfq (customer_id, created_at);
CREATE INDEX rfq_by_status ON rfq.rfq (status, created_at);
CREATE INDEX rfq_by_engineer ON rfq.rfq (engineer_user_id, status);

CREATE TABLE rfq.rfq_status_history
(
    id          UUID        NOT NULL PRIMARY KEY,
    rfq_id      UUID        NOT NULL REFERENCES rfq.rfq (id),
    from_status TEXT,
    to_status   TEXT        NOT NULL,
    reason      TEXT,
    changed_at  TIMESTAMPTZ NOT NULL,
    changed_by  UUID
);

CREATE INDEX rfq_status_history_by_rfq ON rfq.rfq_status_history (rfq_id, changed_at);

-- A part of a multi-part RFQ (FR-CO-10). Its data lives on revisions; current_revision points at the latest.
CREATE TABLE rfq.part
(
    id                   UUID        NOT NULL PRIMARY KEY,
    rfq_id               UUID        NOT NULL REFERENCES rfq.rfq (id),
    -- P-01, P-02 ...: the label vendors will see instead of the customer's part number.
    position             INT         NOT NULL,
    current_revision     INT         NOT NULL,
    removed              BOOLEAN     NOT NULL DEFAULT FALSE,
    created_at           TIMESTAMPTZ NOT NULL,
    created_by           UUID,
    updated_at           TIMESTAMPTZ NOT NULL,
    updated_by           UUID,
    version              BIGINT      NOT NULL,
    UNIQUE (rfq_id, position)
);

-- One revision of a part (ST-14.4). Revision 1 is edited in place until the RFQ is submitted; after that every
-- change is a new revision with a change note, and earlier revisions are kept unchanged.
CREATE TABLE rfq.part_revision
(
    id                   UUID        NOT NULL PRIMARY KEY,
    part_id              UUID        NOT NULL REFERENCES rfq.part (id),
    revision             INT         NOT NULL,
    name                 TEXT        NOT NULL,
    -- The customer's own part number: identifying, so never shown to vendors (FR-OR-04).
    customer_part_number TEXT,
    material             TEXT,
    quantity             INT,
    tolerance            TEXT,
    notes                TEXT,
    change_note          TEXT,
    created_at           TIMESTAMPTZ NOT NULL,
    created_by           UUID,
    updated_at           TIMESTAMPTZ NOT NULL,
    updated_by           UUID,
    version              BIGINT      NOT NULL,
    UNIQUE (part_id, revision)
);

-- Files of a revision: 2D drawing, 3D model, BOM, tolerance specification or other (FR-CO-10).
CREATE TABLE rfq.revision_file
(
    id          UUID        NOT NULL PRIMARY KEY,
    revision_id UUID        NOT NULL REFERENCES rfq.part_revision (id),
    kind        TEXT        NOT NULL CHECK (kind IN ('DRAWING_2D', 'MODEL_3D', 'BOM', 'TOLERANCE_SPEC', 'OTHER')),
    file_id     UUID        NOT NULL,
    added_at    TIMESTAMPTZ NOT NULL,
    added_by    UUID,
    UNIQUE (revision_id, file_id)
);

CREATE INDEX revision_file_by_file ON rfq.revision_file (file_id);

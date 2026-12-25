-- Engineering review and queries (EP-16, D-45, D-46).

-- The engineer's review of a part (ST-16.1): feasibility, DFM notes for factoryHub, the skills a vendor needs
-- and the description vendors read instead of the customer's part name and notes. Seen by staff only.
CREATE TABLE rfq.part_review
(
    id                 UUID        NOT NULL PRIMARY KEY,
    part_id            UUID        NOT NULL UNIQUE REFERENCES rfq.part (id),
    -- The revision reviewed: a newer revision needs a new review before vendors are invited.
    revision           INT         NOT NULL,
    feasibility        TEXT        NOT NULL CHECK (feasibility IN ('FEASIBLE', 'FEASIBLE_WITH_CHANGES', 'NOT_FEASIBLE')),
    dfm_notes          TEXT,
    -- Skill tag codes, comma separated (vendor.skill_tag.code), for the vendor shortlist (ST-17.1).
    required_skills    TEXT        NOT NULL DEFAULT '',
    vendor_description TEXT,
    created_at         TIMESTAMPTZ NOT NULL,
    created_by         UUID,
    updated_at         TIMESTAMPTZ NOT NULL,
    updated_by         UUID,
    version            BIGINT      NOT NULL
);

-- A query thread between factoryHub and the customer, on the RFQ or one part (ST-16.2). Vendors never take part.
CREATE TABLE rfq.query
(
    id                UUID        NOT NULL PRIMARY KEY,
    rfq_id            UUID        NOT NULL REFERENCES rfq.rfq (id),
    part_id           UUID REFERENCES rfq.part (id),
    subject           TEXT        NOT NULL,
    status            TEXT        NOT NULL CHECK (status IN ('OPEN', 'CLOSED')),
    raised_side       TEXT        NOT NULL CHECK (raised_side IN ('STAFF', 'CUSTOMER')),
    raised_by         UUID,
    raised_at         TIMESTAMPTZ NOT NULL,
    -- First reply from the other side: the response time (ST-16.3).
    answered_at       TIMESTAMPTZ,
    last_message_side TEXT        NOT NULL CHECK (last_message_side IN ('STAFF', 'CUSTOMER')),
    last_message_at   TIMESTAMPTZ NOT NULL,
    closed_at         TIMESTAMPTZ,
    closed_by         UUID,
    created_at        TIMESTAMPTZ NOT NULL,
    created_by        UUID,
    updated_at        TIMESTAMPTZ NOT NULL,
    updated_by        UUID,
    version           BIGINT      NOT NULL
);

CREATE INDEX query_by_rfq ON rfq.query (rfq_id, raised_at);
CREATE INDEX query_open ON rfq.query (status, last_message_at);

-- One message of a thread, with an optional attachment and an optional mark-up: rectangles on one page of a
-- drawing of the RFQ, as fractions of the page ("x,y,w,h;x,y,w,h"), the message being the comment (D-46).
CREATE TABLE rfq.query_message
(
    id                 UUID        NOT NULL PRIMARY KEY,
    query_id           UUID        NOT NULL REFERENCES rfq.query (id),
    side               TEXT        NOT NULL CHECK (side IN ('STAFF', 'CUSTOMER')),
    author_id          UUID,
    body               TEXT        NOT NULL,
    attachment_file_id UUID,
    markup_file_id     UUID,
    markup_page        INT,
    markup_areas       TEXT,
    sent_at            TIMESTAMPTZ NOT NULL
);

CREATE INDEX query_message_by_query ON rfq.query_message (query_id, sent_at);

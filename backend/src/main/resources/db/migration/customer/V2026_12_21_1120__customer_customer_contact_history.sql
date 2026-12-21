-- Customer: a prospective customer starts as a Lead (requirements 4.1) with a Lead Number (D-18).

CREATE SEQUENCE customer.lead_number_seq START WITH 1;

CREATE TABLE customer.customer
(
    id               UUID        NOT NULL PRIMARY KEY,
    lead_number      TEXT        NOT NULL UNIQUE,
    company_name     TEXT        NOT NULL,
    company_name_key TEXT        NOT NULL,
    primary_industry TEXT        NOT NULL,
    location         TEXT        NOT NULL,
    status           TEXT        NOT NULL,
    source           TEXT        NOT NULL CHECK (source IN ('SELF_REGISTERED', 'INVITED')),
    invited_by       UUID,
    duplicate_flag   BOOLEAN     NOT NULL DEFAULT FALSE,
    duplicate_reason TEXT,
    created_at       TIMESTAMPTZ NOT NULL,
    created_by       UUID,
    updated_at       TIMESTAMPTZ NOT NULL,
    updated_by       UUID,
    version          BIGINT      NOT NULL
);

CREATE INDEX customer_by_name_key ON customer.customer (company_name_key);
CREATE INDEX customer_by_status ON customer.customer (status, created_at);

CREATE TABLE customer.customer_contact
(
    id          UUID        NOT NULL PRIMARY KEY,
    customer_id UUID        NOT NULL REFERENCES customer.customer (id),
    name        TEXT        NOT NULL,
    email       TEXT        NOT NULL,
    mobile      TEXT        NOT NULL,
    is_primary  BOOLEAN     NOT NULL,
    user_id     UUID,
    created_at  TIMESTAMPTZ NOT NULL,
    created_by  UUID,
    updated_at  TIMESTAMPTZ NOT NULL,
    updated_by  UUID,
    version     BIGINT      NOT NULL
);

CREATE INDEX customer_contact_by_customer ON customer.customer_contact (customer_id);
CREATE INDEX customer_contact_by_mobile ON customer.customer_contact (mobile);
CREATE INDEX customer_contact_by_email ON customer.customer_contact (lower(email));

CREATE TABLE customer.customer_status_history
(
    id          UUID        NOT NULL PRIMARY KEY,
    customer_id UUID        NOT NULL REFERENCES customer.customer (id),
    from_status TEXT,
    to_status   TEXT        NOT NULL,
    reason      TEXT,
    changed_at  TIMESTAMPTZ NOT NULL,
    changed_by  UUID
);

CREATE INDEX customer_status_history_by_customer ON customer.customer_status_history (customer_id, changed_at);

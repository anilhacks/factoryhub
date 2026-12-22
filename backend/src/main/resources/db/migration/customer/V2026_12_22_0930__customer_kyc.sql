-- Customer KYC (FR-CO-02, FR-CO-03; ST-06.3 to ST-06.5). The checklist is a list back office admins
-- maintain (D-24); each customer has at most one current document per checklist item.

ALTER TABLE customer.customer
    ADD COLUMN legal_name           TEXT,
    ADD COLUMN gstin                TEXT,
    ADD COLUMN pan                  TEXT,
    ADD COLUMN cin                  TEXT,
    ADD COLUMN bank_account_name    TEXT,
    ADD COLUMN bank_account_number  TEXT,
    ADD COLUMN bank_ifsc            TEXT,
    ADD COLUMN bank_name            TEXT,
    ADD COLUMN kyc_submitted_at     TIMESTAMPTZ,
    ADD COLUMN kyc_verified_at      TIMESTAMPTZ,
    ADD COLUMN kyc_rejection_reason TEXT,
    ADD COLUMN gstin_check_status   TEXT,
    ADD COLUMN gstin_legal_name     TEXT,
    ADD COLUMN pan_check_status     TEXT,
    ADD COLUMN pan_legal_name       TEXT,
    ADD COLUMN name_match_score     INT CHECK (name_match_score BETWEEN 0 AND 100),
    ADD COLUMN tax_ids_checked_at   TIMESTAMPTZ;

CREATE INDEX customer_by_gstin ON customer.customer (gstin);

CREATE TABLE customer.customer_address
(
    id           UUID        NOT NULL PRIMARY KEY,
    customer_id  UUID        NOT NULL REFERENCES customer.customer (id),
    kind         TEXT        NOT NULL CHECK (kind IN ('REGISTERED', 'OFFICE', 'FACTORY')),
    address_line TEXT        NOT NULL,
    city         TEXT        NOT NULL,
    state        TEXT        NOT NULL,
    pincode      TEXT        NOT NULL,
    sort_order   INT         NOT NULL,
    created_at   TIMESTAMPTZ NOT NULL,
    created_by   UUID,
    updated_at   TIMESTAMPTZ NOT NULL,
    updated_by   UUID,
    version      BIGINT      NOT NULL
);

CREATE INDEX customer_address_by_customer ON customer.customer_address (customer_id);

CREATE TABLE customer.kyc_requirement
(
    id          UUID        NOT NULL PRIMARY KEY,
    code        TEXT        NOT NULL UNIQUE,
    name        TEXT        NOT NULL,
    description TEXT,
    mandatory   BOOLEAN     NOT NULL,
    active      BOOLEAN     NOT NULL,
    sort_order  INT         NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL,
    created_by  UUID,
    updated_at  TIMESTAMPTZ NOT NULL,
    updated_by  UUID,
    version     BIGINT      NOT NULL
);

-- Default checklist (D-24).
INSERT INTO customer.kyc_requirement (id, code, name, description, mandatory, active, sort_order, created_at, updated_at, version)
VALUES ('01940000-0000-7000-8000-000000000001', 'GST_CERTIFICATE', 'GST registration certificate',
        'Form GST REG-06 for the GSTIN entered above', TRUE, TRUE, 10, now(), now(), 0),
       ('01940000-0000-7000-8000-000000000002', 'PAN_CARD', 'PAN card', 'PAN card of the company', TRUE, TRUE, 20, now(), now(), 0),
       ('01940000-0000-7000-8000-000000000003', 'INCORPORATION_CERTIFICATE', 'Certificate of incorporation',
        'Company registration or CIN certificate', TRUE, TRUE, 30, now(), now(), 0),
       ('01940000-0000-7000-8000-000000000004', 'BANK_PROOF', 'Cancelled cheque or bank letter',
        'Shows the account name, number and IFSC entered above', TRUE, TRUE, 40, now(), now(), 0);

CREATE TABLE customer.kyc_document
(
    id               UUID        NOT NULL PRIMARY KEY,
    customer_id      UUID        NOT NULL REFERENCES customer.customer (id),
    requirement_code TEXT        NOT NULL,
    file_id          UUID        NOT NULL,
    file_name        TEXT        NOT NULL,
    content_type     TEXT        NOT NULL,
    size_bytes       BIGINT      NOT NULL,
    status           TEXT        NOT NULL CHECK (status IN ('UPLOADED', 'APPROVED', 'REJECTED')),
    reason           TEXT,
    uploaded_by      UUID        NOT NULL,
    uploaded_at      TIMESTAMPTZ NOT NULL,
    reviewed_by      UUID,
    reviewed_at      TIMESTAMPTZ,
    created_at       TIMESTAMPTZ NOT NULL,
    created_by       UUID,
    updated_at       TIMESTAMPTZ NOT NULL,
    updated_by       UUID,
    version          BIGINT      NOT NULL,
    UNIQUE (customer_id, requirement_code)
);

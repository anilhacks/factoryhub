-- Customer activation (D-28): needs profile (ST-07.1), RM and engineer assignment (ST-07.2), payment
-- terms (ST-07.3), NDA and MSA (ST-08.1, ST-08.2, D-31) and the Customer ID (ST-08.4, D-30).

ALTER TABLE customer.customer
    ADD COLUMN customer_number           TEXT UNIQUE,
    ADD COLUMN rm_user_id                UUID,
    ADD COLUMN engineer_user_id          UUID,
    ADD COLUMN payment_terms             TEXT CHECK (payment_terms IN ('ADVANCE', 'MILESTONE')),
    ADD COLUMN payment_terms_accepted_at TIMESTAMPTZ,
    ADD COLUMN payment_terms_accepted_by UUID,
    ADD COLUMN profiled_at               TIMESTAMPTZ,
    ADD COLUMN activated_at              TIMESTAMPTZ;

CREATE INDEX customer_by_rm ON customer.customer (rm_user_id);
CREATE INDEX customer_by_engineer ON customer.customer (engineer_user_id);

-- Customer IDs, EFG-CLT-0001 (D-30).
CREATE SEQUENCE customer.customer_number_seq;

-- What the customer makes, for routing RFQs and matching vendors (FR-CO-04).
CREATE TABLE customer.needs_profile
(
    id             UUID        NOT NULL PRIMARY KEY,
    customer_id    UUID        NOT NULL UNIQUE REFERENCES customer.customer (id),
    processes      TEXT        NOT NULL,
    other_process  TEXT,
    materials      TEXT,
    monthly_volume TEXT,
    batch_size     TEXT,
    tolerances     TEXT,
    notes          TEXT,
    created_at     TIMESTAMPTZ NOT NULL,
    created_by     UUID,
    updated_at     TIMESTAMPTZ NOT NULL,
    updated_by     UUID,
    version        BIGINT      NOT NULL
);

-- Who was the RM or engineer when, and whether chosen by hand or by the rule (FR-CO-05).
CREATE TABLE customer.assignment_history
(
    id          UUID        NOT NULL PRIMARY KEY,
    customer_id UUID        NOT NULL REFERENCES customer.customer (id),
    role        TEXT        NOT NULL CHECK (role IN ('RM', 'ENGINEER')),
    user_id     UUID        NOT NULL,
    method      TEXT        NOT NULL CHECK (method IN ('MANUAL', 'AUTO')),
    assigned_at TIMESTAMPTZ NOT NULL,
    assigned_by UUID
);

CREATE INDEX assignment_history_by_customer ON customer.assignment_history (customer_id, assigned_at);

-- NDA and MSA. A renewal is a new revision of the same kind; the newest revision is the current one.
CREATE TABLE customer.agreement
(
    id                  UUID        NOT NULL PRIMARY KEY,
    customer_id         UUID        NOT NULL REFERENCES customer.customer (id),
    kind                TEXT        NOT NULL CHECK (kind IN ('NDA', 'MSA')),
    revision            INT         NOT NULL,
    status              TEXT        NOT NULL CHECK (status IN ('SENT', 'SIGNED', 'VERIFIED', 'REJECTED', 'SUPERSEDED', 'EXPIRED')),
    template_code       TEXT        NOT NULL,
    template_version    INT         NOT NULL,
    generated_file_id   UUID        NOT NULL,
    signed_file_id      UUID,
    signed_uploaded_at  TIMESTAMPTZ,
    signed_uploaded_by  UUID,
    decided_at          TIMESTAMPTZ,
    decided_by          UUID,
    rejection_reason    TEXT,
    valid_from          DATE,
    valid_until         DATE,
    renewal_reminded_at TIMESTAMPTZ,
    created_at          TIMESTAMPTZ NOT NULL,
    created_by          UUID,
    updated_at          TIMESTAMPTZ NOT NULL,
    updated_by          UUID,
    version             BIGINT      NOT NULL,
    UNIQUE (customer_id, kind, revision),
    CHECK (status <> 'VERIFIED' OR (valid_from IS NOT NULL AND valid_until IS NOT NULL AND valid_until > valid_from))
);

CREATE INDEX agreement_expiring ON customer.agreement (valid_until) WHERE status = 'VERIFIED';

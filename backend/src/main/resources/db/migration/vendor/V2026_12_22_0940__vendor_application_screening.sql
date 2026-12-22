-- Full vendor application (FR-VO-01, D-25; ST-09.6, ST-09.2), completeness check (FR-VO-02; ST-09.3)
-- and desk screening with skill tags and a preliminary tier (FR-VO-03; ST-09.4, ST-09.5).

ALTER TABLE vendor.vendor
    ADD COLUMN legal_name              TEXT,
    ADD COLUMN pan                     TEXT,
    ADD COLUMN udyam_number            TEXT,
    ADD COLUMN factory_address         TEXT,
    ADD COLUMN factory_city            TEXT,
    ADD COLUMN factory_state           TEXT,
    ADD COLUMN factory_pincode         TEXT,
    ADD COLUMN bank_account_name       TEXT,
    ADD COLUMN bank_account_number     TEXT,
    ADD COLUMN bank_ifsc               TEXT,
    ADD COLUMN bank_name               TEXT,
    ADD COLUMN application_submitted_at TIMESTAMPTZ,
    ADD COLUMN missing_items           TEXT,
    ADD COLUMN return_reason           TEXT,
    ADD COLUMN rejection_reason        TEXT,
    ADD COLUMN gstin_check_status      TEXT,
    ADD COLUMN gstin_legal_name        TEXT,
    ADD COLUMN pan_check_status        TEXT,
    ADD COLUMN pan_legal_name          TEXT,
    ADD COLUMN name_match_score        INT CHECK (name_match_score BETWEEN 0 AND 100),
    ADD COLUMN tax_ids_checked_at      TIMESTAMPTZ,
    ADD COLUMN tier_id                 UUID,
    ADD COLUMN screening_note          TEXT,
    ADD COLUMN screened_at             TIMESTAMPTZ,
    ADD COLUMN screened_by             UUID;

ALTER TABLE vendor.vendor_contact
    ADD COLUMN designation TEXT;

CREATE TABLE vendor.document_requirement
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

INSERT INTO vendor.document_requirement (id, code, name, description, mandatory, active, sort_order, created_at, updated_at, version)
VALUES ('01940000-0000-7000-8000-000000000101', 'GST_CERTIFICATE', 'GST registration certificate',
        'Form GST REG-06 for the GSTIN you registered with', TRUE, TRUE, 10, now(), now(), 0),
       ('01940000-0000-7000-8000-000000000102', 'PAN_CARD', 'PAN card', 'PAN card of the company', TRUE, TRUE, 20, now(), now(), 0),
       ('01940000-0000-7000-8000-000000000103', 'UDYAM_CERTIFICATE', 'Udyam (MSME) registration certificate',
        'If the company is registered as an MSME', FALSE, TRUE, 30, now(), now(), 0),
       ('01940000-0000-7000-8000-000000000104', 'BANK_PROOF', 'Cancelled cheque or bank letter',
        'Shows the account name, number and IFSC entered above', TRUE, TRUE, 40, now(), now(), 0);

CREATE TABLE vendor.vendor_document
(
    id               UUID        NOT NULL PRIMARY KEY,
    vendor_id        UUID        NOT NULL REFERENCES vendor.vendor (id),
    requirement_code TEXT        NOT NULL,
    file_id          UUID        NOT NULL,
    file_name        TEXT        NOT NULL,
    content_type     TEXT        NOT NULL,
    size_bytes       BIGINT      NOT NULL,
    uploaded_by      UUID        NOT NULL,
    uploaded_at      TIMESTAMPTZ NOT NULL,
    created_at       TIMESTAMPTZ NOT NULL,
    created_by       UUID,
    updated_at       TIMESTAMPTZ NOT NULL,
    updated_by       UUID,
    version          BIGINT      NOT NULL,
    UNIQUE (vendor_id, requirement_code)
);

CREATE TABLE vendor.machine
(
    id             UUID        NOT NULL PRIMARY KEY,
    vendor_id      UUID        NOT NULL REFERENCES vendor.vendor (id),
    machine_type   TEXT        NOT NULL,
    make           TEXT        NOT NULL,
    model          TEXT,
    quantity       INT         NOT NULL CHECK (quantity > 0),
    bed_size       TEXT,
    precision_note TEXT,
    claim_status   TEXT        NOT NULL CHECK (claim_status IN ('PENDING', 'ACCEPTED', 'QUERIED')),
    claim_note     TEXT,
    reviewed_by    UUID,
    reviewed_at    TIMESTAMPTZ,
    created_at     TIMESTAMPTZ NOT NULL,
    created_by     UUID,
    updated_at     TIMESTAMPTZ NOT NULL,
    updated_by     UUID,
    version        BIGINT      NOT NULL
);

CREATE INDEX machine_by_vendor ON vendor.machine (vendor_id);

-- Masters back office admins maintain (D-26).
CREATE TABLE vendor.skill_tag
(
    id         UUID        NOT NULL PRIMARY KEY,
    code       TEXT        NOT NULL UNIQUE,
    name       TEXT        NOT NULL,
    active     BOOLEAN     NOT NULL,
    sort_order INT         NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_at TIMESTAMPTZ NOT NULL,
    updated_by UUID,
    version    BIGINT      NOT NULL
);

-- Starting skills: the processes named in FR-CO-04.
INSERT INTO vendor.skill_tag (id, code, name, active, sort_order, created_at, updated_at, version)
VALUES ('01940000-0000-7000-8000-000000000201', 'CNC', 'CNC machining', TRUE, 10, now(), now(), 0),
       ('01940000-0000-7000-8000-000000000202', 'VMC', 'VMC machining', TRUE, 20, now(), now(), 0),
       ('01940000-0000-7000-8000-000000000203', 'TURNING', 'Turning', TRUE, 30, now(), now(), 0),
       ('01940000-0000-7000-8000-000000000204', 'HEAVY_FABRICATION', 'Heavy fabrication', TRUE, 40, now(), now(), 0),
       ('01940000-0000-7000-8000-000000000205', 'CUTTING', 'Cutting', TRUE, 50, now(), now(), 0),
       ('01940000-0000-7000-8000-000000000206', 'TOOLING', 'Tooling', TRUE, 60, now(), now(), 0);

-- Machining tiers: none preset until O-09 decides how many and what defines each.
CREATE TABLE vendor.tier
(
    id          UUID        NOT NULL PRIMARY KEY,
    code        TEXT        NOT NULL UNIQUE,
    name        TEXT        NOT NULL,
    description TEXT,
    active      BOOLEAN     NOT NULL,
    sort_order  INT         NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL,
    created_by  UUID,
    updated_at  TIMESTAMPTZ NOT NULL,
    updated_by  UUID,
    version     BIGINT      NOT NULL
);

ALTER TABLE vendor.vendor
    ADD CONSTRAINT vendor_tier_fkey FOREIGN KEY (tier_id) REFERENCES vendor.tier (id);

CREATE TABLE vendor.vendor_skill
(
    vendor_id    UUID NOT NULL REFERENCES vendor.vendor (id),
    skill_tag_id UUID NOT NULL REFERENCES vendor.skill_tag (id),
    PRIMARY KEY (vendor_id, skill_tag_id)
);

-- Vendor validation (D-33): verified machines from the technical audit (FR-VO-09), rate card (FR-VO-13),
-- NDA, SLA, QAP and confidentiality policy (FR-VO-14, FR-VO-15, D-36) and the Vendor ID (FR-VO-16, D-35).

ALTER TABLE vendor.vendor
    ADD COLUMN vendor_number           TEXT UNIQUE,
    ADD COLUMN technically_approved_at TIMESTAMPTZ,
    ADD COLUMN commercials_agreed_at   TIMESTAMPTZ,
    ADD COLUMN activated_at            TIMESTAMPTZ;

-- Vendor IDs, EFG-VND-0001 (D-35).
CREATE SEQUENCE vendor.vendor_number_seq;

-- What the technical audit found for each declared machine; only verified machines are used for matching.
ALTER TABLE vendor.machine
    ADD COLUMN audit_verified     BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN verified_precision TEXT,
    ADD COLUMN calibration_status TEXT CHECK (calibration_status IN ('CALIBRATED', 'DUE_SOON', 'OVERDUE', 'NOT_REQUIRED')),
    ADD COLUMN calibration_due    DATE,
    ADD COLUMN verified_at        TIMESTAMPTZ;

CREATE TABLE vendor.rate_card
(
    id                       UUID          NOT NULL PRIMARY KEY,
    vendor_id                UUID          NOT NULL UNIQUE REFERENCES vendor.vendor (id),
    material_handling_cost   NUMERIC(14, 2),
    material_handling_note   TEXT,
    capacity_hours_per_month INT CHECK (capacity_hours_per_month > 0),
    capacity_note            TEXT,
    payment_terms_days       INT CHECK (payment_terms_days >= 0),
    payment_terms_note       TEXT,
    notes                    TEXT,
    created_at               TIMESTAMPTZ   NOT NULL,
    created_by               UUID,
    updated_at               TIMESTAMPTZ   NOT NULL,
    updated_by               UUID,
    version                  BIGINT        NOT NULL
);

-- Hourly machining rate by machine type, in rupees.
CREATE TABLE vendor.rate_card_line
(
    id           UUID           NOT NULL PRIMARY KEY,
    rate_card_id UUID           NOT NULL REFERENCES vendor.rate_card (id) ON DELETE CASCADE,
    machine_type TEXT           NOT NULL,
    hourly_rate  NUMERIC(14, 2) NOT NULL CHECK (hourly_rate > 0),
    sort_order   INT            NOT NULL,
    UNIQUE (rate_card_id, machine_type)
);

CREATE INDEX rate_card_line_by_type ON vendor.rate_card_line (machine_type);

-- A renewal is a new revision of the same kind; the newest revision is the current one.
CREATE TABLE vendor.agreement
(
    id                  UUID        NOT NULL PRIMARY KEY,
    vendor_id           UUID        NOT NULL REFERENCES vendor.vendor (id),
    kind                TEXT        NOT NULL CHECK (kind IN ('NDA', 'SLA', 'QAP', 'CONFIDENTIALITY')),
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
    last_reminded_at    TIMESTAMPTZ,
    renewal_reminded_at TIMESTAMPTZ,
    created_at          TIMESTAMPTZ NOT NULL,
    created_by          UUID,
    updated_at          TIMESTAMPTZ NOT NULL,
    updated_by          UUID,
    version             BIGINT      NOT NULL,
    UNIQUE (vendor_id, kind, revision),
    CHECK (status <> 'VERIFIED' OR (valid_from IS NOT NULL AND valid_until IS NOT NULL AND valid_until > valid_from))
);

CREATE INDEX vendor_agreement_expiring ON vendor.agreement (valid_until) WHERE status = 'VERIFIED';

-- Vendor: registration creates the vendor with basic company details, status Applied (D-17).
-- The full application (PAN, Udyam, bank details, machines) is added by ST-09.6 and ST-09.2.

CREATE TABLE vendor.vendor
(
    id               UUID        NOT NULL PRIMARY KEY,
    company_name     TEXT        NOT NULL,
    company_name_key TEXT        NOT NULL,
    gstin            TEXT        NOT NULL,
    factory_location TEXT        NOT NULL,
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

CREATE UNIQUE INDEX vendor_gstin_unique ON vendor.vendor (gstin);
CREATE INDEX vendor_by_name_key ON vendor.vendor (company_name_key);
CREATE INDEX vendor_by_status ON vendor.vendor (status, created_at);

CREATE TABLE vendor.vendor_contact
(
    id         UUID        NOT NULL PRIMARY KEY,
    vendor_id  UUID        NOT NULL REFERENCES vendor.vendor (id),
    name       TEXT        NOT NULL,
    email      TEXT        NOT NULL,
    mobile     TEXT        NOT NULL,
    is_primary BOOLEAN     NOT NULL,
    user_id    UUID,
    created_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_at TIMESTAMPTZ NOT NULL,
    updated_by UUID,
    version    BIGINT      NOT NULL
);

CREATE INDEX vendor_contact_by_vendor ON vendor.vendor_contact (vendor_id);
CREATE INDEX vendor_contact_by_mobile ON vendor.vendor_contact (mobile);

CREATE TABLE vendor.vendor_status_history
(
    id          UUID        NOT NULL PRIMARY KEY,
    vendor_id   UUID        NOT NULL REFERENCES vendor.vendor (id),
    from_status TEXT,
    to_status   TEXT        NOT NULL,
    reason      TEXT,
    changed_at  TIMESTAMPTZ NOT NULL,
    changed_by  UUID
);

CREATE INDEX vendor_status_history_by_vendor ON vendor.vendor_status_history (vendor_id, changed_at);

-- Customer quotations and follow-up (EP-18, D-52 to D-56). The quotation holds factoryHub's cost and margin for
-- staff; the customer sees only prices, lead times and terms (FR-CF-02).

-- Quotation Numbers QTN-000001 (O-07 interim, D-52); revisions keep the number and add -R1, -R2.
CREATE SEQUENCE quote.quotation_number_seq;

-- Admin settings (ST-18.1): margin, approval threshold, validity, GST and default terms.
CREATE TABLE quote.setting
(
    code       TEXT        NOT NULL PRIMARY KEY,
    value      TEXT        NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    updated_by UUID
);

INSERT INTO quote.setting (code, value, updated_at)
VALUES ('DEFAULT_MARGIN_PERCENT', '15', now()),
       ('APPROVAL_BELOW_MARGIN_PERCENT', '10', now()),
       ('VALIDITY_DAYS', '30', now()),
       ('GST_PERCENT', '18', now()),
       ('EXPIRY_REMINDER_DAYS', '3', now()),
       ('PAYMENT_TERMS', '100% against proforma invoice before dispatch', now()),
       ('DELIVERY_TERMS', 'Ex-works; packing in wooden boxes included', now());

-- Reasons an enquiry is lost (ST-18.5), maintained by admins.
CREATE TABLE quote.lost_reason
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

INSERT INTO quote.lost_reason (id, code, name, active, sort_order, created_at, updated_at, version)
VALUES ('01940000-0000-7000-8000-000000000401', 'PRICE_TOO_HIGH', 'Price too high', TRUE, 10, now(), now(), 0),
       ('01940000-0000-7000-8000-000000000402', 'LEAD_TIME_TOO_LONG', 'Lead time too long', TRUE, 20, now(), now(), 0),
       ('01940000-0000-7000-8000-000000000403', 'LOST_TO_COMPETITOR', 'Lost to a competitor', TRUE, 30, now(), now(), 0),
       ('01940000-0000-7000-8000-000000000404', 'PROJECT_CANCELLED', 'Project cancelled', TRUE, 40, now(), now(), 0),
       ('01940000-0000-7000-8000-000000000405', 'NO_RESPONSE', 'No response from the client', TRUE, 50, now(), now(), 0);

-- One version of the quotation for an RFQ (ST-18.1, ST-18.2, ST-18.5). Amounts in INR.
CREATE TABLE quote.quotation
(
    id                      UUID          NOT NULL PRIMARY KEY,
    rfq_id                  UUID          NOT NULL,
    customer_id             UUID          NOT NULL,
    -- QTN-000001, set when the first version is sent and kept by every revision.
    number                  TEXT,
    revision                INT           NOT NULL,
    status                  TEXT          NOT NULL CHECK (status IN ('DRAFT', 'AWAITING_APPROVAL', 'SENT', 'ACCEPTED',
                                                                     'REJECTED', 'REVISION_REQUESTED', 'SUPERSEDED',
                                                                     'CLOSED')),
    valid_until             DATE          NOT NULL,
    payment_terms           TEXT,
    delivery_terms          TEXT,
    notes                   TEXT,
    logistics_charge        NUMERIC(14, 2) NOT NULL DEFAULT 0,
    logistics_gst_percent   NUMERIC(5, 2) NOT NULL,
    parts_total             NUMERIC(16, 2) NOT NULL DEFAULT 0,
    subtotal                NUMERIC(16, 2) NOT NULL DEFAULT 0,
    gst_amount              NUMERIC(16, 2) NOT NULL DEFAULT 0,
    total                   NUMERIC(16, 2) NOT NULL DEFAULT 0,
    -- factoryHub only: what the parts cost and the lowest line margin, which decides whether approval is needed.
    cost_total              NUMERIC(16, 2) NOT NULL DEFAULT 0,
    lowest_margin_percent   NUMERIC(7, 2),
    approval_threshold      NUMERIC(5, 2) NOT NULL,
    approval_requested_at   TIMESTAMPTZ,
    approval_requested_by   UUID,
    approved_at             TIMESTAMPTZ,
    approved_by             UUID,
    approval_note           TEXT,
    returned_note           TEXT,
    sent_at                 TIMESTAMPTZ,
    sent_by                 UUID,
    pdf_file_id             UUID,
    template_version        INT,
    decided_at              TIMESTAMPTZ,
    decided_by              UUID,
    decision_note           TEXT,
    expiry_reminded_at      TIMESTAMPTZ,
    created_at              TIMESTAMPTZ   NOT NULL,
    created_by              UUID,
    updated_at              TIMESTAMPTZ   NOT NULL,
    updated_by              UUID,
    version                 BIGINT        NOT NULL,
    UNIQUE (number, revision)
);

CREATE INDEX quotation_by_rfq ON quote.quotation (rfq_id, revision);
CREATE INDEX quotation_expiry ON quote.quotation (status, valid_until);
-- At most one version being prepared per RFQ.
CREATE UNIQUE INDEX quotation_one_open ON quote.quotation (rfq_id) WHERE status IN ('DRAFT', 'AWAITING_APPROVAL');

-- A priced part (ST-18.1). The vendor and its cost stay with factoryHub.
CREATE TABLE quote.quotation_line
(
    id                    UUID           NOT NULL PRIMARY KEY,
    quotation_id          UUID           NOT NULL REFERENCES quote.quotation (id),
    position              INT            NOT NULL,
    part_id               UUID           NOT NULL,
    part_label            TEXT           NOT NULL,
    part_revision         INT            NOT NULL,
    -- What the customer reads: their part name and number.
    description           TEXT           NOT NULL,
    quantity              INT            NOT NULL CHECK (quantity > 0),
    invite_id             UUID           NOT NULL,
    vendor_unit_cost      NUMERIC(14, 2) NOT NULL,
    vendor_lead_time_days INT            NOT NULL,
    material_per_unit     NUMERIC(14, 2) NOT NULL DEFAULT 0,
    inspection_per_unit   NUMERIC(14, 2) NOT NULL DEFAULT 0,
    margin_percent        NUMERIC(5, 2)  NOT NULL,
    unit_price            NUMERIC(14, 2) NOT NULL,
    gst_percent           NUMERIC(5, 2)  NOT NULL,
    lead_time_days        INT            NOT NULL CHECK (lead_time_days > 0),
    created_at            TIMESTAMPTZ    NOT NULL,
    created_by            UUID,
    updated_at            TIMESTAMPTZ    NOT NULL,
    updated_by            UUID,
    version               BIGINT         NOT NULL,
    UNIQUE (quotation_id, part_id)
);

-- Calls, emails and meetings with the client after a quote (ST-18.4). Append-only.
CREATE TABLE quote.activity
(
    id           UUID        NOT NULL PRIMARY KEY,
    rfq_id       UUID        NOT NULL,
    quotation_id UUID,
    kind         TEXT        NOT NULL CHECK (kind IN ('CALL', 'EMAIL', 'MEETING', 'NOTE')),
    note         TEXT        NOT NULL,
    occurred_at  TIMESTAMPTZ NOT NULL,
    recorded_at  TIMESTAMPTZ NOT NULL,
    recorded_by  UUID
);

CREATE INDEX activity_by_rfq ON quote.activity (rfq_id, occurred_at);

CREATE FUNCTION quote.reject_activity_change() RETURNS trigger
    LANGUAGE plpgsql AS
$$
BEGIN
    RAISE EXCEPTION 'quote.activity is append-only';
END;
$$;

CREATE TRIGGER activity_append_only
    BEFORE UPDATE OR DELETE ON quote.activity
    FOR EACH ROW EXECUTE FUNCTION quote.reject_activity_change();

-- Why an enquiry was lost (ST-18.5).
CREATE TABLE quote.lost_enquiry
(
    rfq_id      UUID        NOT NULL PRIMARY KEY,
    reason_code TEXT        NOT NULL,
    reason_name TEXT        NOT NULL,
    note        TEXT,
    recorded_at TIMESTAMPTZ NOT NULL,
    recorded_by UUID
);

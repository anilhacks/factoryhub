-- Vendor RFQ distribution and quoting (EP-17, ST-15.5; D-47 to D-50). Vendors know an RFQ only by its Ref No.;
-- nothing here holds client data.

-- One vendor asked to quote one RFQ (ST-17.2). Sending again updates the row.
CREATE TABLE quote.vendor_invite
(
    id              UUID        NOT NULL PRIMARY KEY,
    rfq_id          UUID        NOT NULL,
    vendor_id       UUID        NOT NULL,
    status          TEXT        NOT NULL CHECK (status IN ('INVITED', 'QUOTED', 'DECLINED', 'CLOSED')),
    due_at          TIMESTAMPTZ NOT NULL,
    instructions    TEXT,
    invited_at      TIMESTAMPTZ NOT NULL,
    invited_by      UUID,
    -- A part was revised after the invite was sent: the vendor's drawings or quote may be out of date.
    outdated        BOOLEAN     NOT NULL DEFAULT FALSE,
    outdated_note   TEXT,
    reminded_at     TIMESTAMPTZ,
    declined_reason TEXT,
    closed_reason   TEXT,
    created_at      TIMESTAMPTZ NOT NULL,
    created_by      UUID,
    updated_at      TIMESTAMPTZ NOT NULL,
    updated_by      UUID,
    version         BIGINT      NOT NULL,
    UNIQUE (rfq_id, vendor_id)
);

CREATE INDEX vendor_invite_by_vendor ON quote.vendor_invite (vendor_id, invited_at);
CREATE INDEX vendor_invite_due ON quote.vendor_invite (status, due_at);

-- A vendor's quote on an invite (ST-17.4): one per invite, editable until the due date.
CREATE TABLE quote.vendor_quote
(
    id           UUID        NOT NULL PRIMARY KEY,
    invite_id    UUID        NOT NULL UNIQUE REFERENCES quote.vendor_invite (id),
    remarks      TEXT,
    submitted_at TIMESTAMPTZ NOT NULL,
    submitted_by UUID,
    -- 1 when first submitted, then +1 on each change.
    edition      INT         NOT NULL,
    created_at   TIMESTAMPTZ NOT NULL,
    created_by   UUID,
    updated_at   TIMESTAMPTZ NOT NULL,
    updated_by   UUID,
    version      BIGINT      NOT NULL
);

-- Price per unit in INR excluding GST and lead time in days, per part (D-49).
CREATE TABLE quote.vendor_quote_line
(
    id             UUID    NOT NULL PRIMARY KEY,
    quote_id       UUID    NOT NULL REFERENCES quote.vendor_quote (id),
    part_id        UUID    NOT NULL,
    part_revision  INT     NOT NULL,
    feasibility    TEXT    NOT NULL CHECK (feasibility IN ('CAN_MAKE', 'CAN_MAKE_WITH_CHANGES', 'CANNOT_MAKE')),
    unit_price     NUMERIC(14, 2) CHECK (unit_price > 0),
    lead_time_days INT CHECK (lead_time_days > 0),
    remarks        TEXT,
    UNIQUE (quote_id, part_id),
    CHECK (feasibility = 'CANNOT_MAKE' OR (unit_price IS NOT NULL AND lead_time_days IS NOT NULL))
);

-- The vendor chosen for each part (ST-17.5), the basis of the customer quote (EP-18).
CREATE TABLE quote.part_selection
(
    part_id     UUID        NOT NULL PRIMARY KEY,
    rfq_id      UUID        NOT NULL,
    invite_id   UUID        NOT NULL REFERENCES quote.vendor_invite (id),
    note        TEXT,
    selected_at TIMESTAMPTZ NOT NULL,
    selected_by UUID
);

CREATE INDEX part_selection_by_rfq ON quote.part_selection (rfq_id);

-- Every drawing a vendor user downloaded (ST-15.5, FR-CF-05): what, by whom, whether watermarked.
CREATE TABLE quote.vendor_download
(
    id            UUID        NOT NULL PRIMARY KEY,
    invite_id     UUID        NOT NULL REFERENCES quote.vendor_invite (id),
    vendor_id     UUID        NOT NULL,
    user_id       UUID        NOT NULL,
    file_id       UUID        NOT NULL,
    watermarked   BOOLEAN     NOT NULL,
    client_ip     TEXT,
    downloaded_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX vendor_download_by_user ON quote.vendor_download (user_id, downloaded_at);
CREATE INDEX vendor_download_by_invite ON quote.vendor_download (invite_id, downloaded_at);

-- Append-only, like the audit trail.
CREATE FUNCTION quote.reject_download_change() RETURNS trigger
    LANGUAGE plpgsql AS
$$
BEGIN
    RAISE EXCEPTION 'quote.vendor_download is append-only';
END;
$$;

CREATE TRIGGER vendor_download_append_only
    BEFORE UPDATE OR DELETE ON quote.vendor_download
    FOR EACH ROW EXECUTE FUNCTION quote.reject_download_change();

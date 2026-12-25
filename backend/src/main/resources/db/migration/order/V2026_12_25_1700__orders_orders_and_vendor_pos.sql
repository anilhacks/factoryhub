-- Order creation and vendor POs (EP-19, ST-20.1, ST-20.2; D-57 to D-60). An order locks the accepted quotation's
-- prices and part revisions; a vendor PO goes to one vendor by Ref No. only, never with client data (FR-CF-01).

-- Order Numbers ORD-000001 and vendor PO Numbers VPO-000001 (O-07 interim, D-57).
CREATE SEQUENCE orders.order_number_seq;
CREATE SEQUENCE orders.vendor_po_number_seq;

-- The client's order against an accepted quotation (ST-19.1, ST-19.2). Amounts in INR.
CREATE TABLE orders.sales_order
(
    id                    UUID          NOT NULL PRIMARY KEY,
    -- ORD-000001, issued when Sales confirms the order.
    order_number          TEXT UNIQUE,
    rfq_id                UUID          NOT NULL,
    customer_id           UUID          NOT NULL,
    quotation_id          UUID          NOT NULL,
    quotation_number      TEXT          NOT NULL,
    status                TEXT          NOT NULL CHECK (status IN ('PO_RECEIVED', 'PO_RETURNED', 'CONFIRMED',
                                                                   'ACCEPTED_BY_OPERATIONS', 'VENDOR_PO_ISSUED',
                                                                   'CANCELLED')),
    -- PORTAL: the client placed it; SALES: Sales recorded a PO that came by email.
    po_source             TEXT          NOT NULL CHECK (po_source IN ('PORTAL', 'SALES')),
    po_number             TEXT          NOT NULL,
    po_date               DATE          NOT NULL,
    po_value              NUMERIC(14, 2) NOT NULL,
    po_file_id            UUID,
    po_note               TEXT,
    -- How far the PO value is from the quotation total, and whether that is beyond the tolerance (D-58).
    po_difference_percent NUMERIC(7, 2) NOT NULL,
    po_flagged            BOOLEAN       NOT NULL,
    returned_note         TEXT,
    confirm_note          TEXT,
    confirmed_at          TIMESTAMPTZ,
    confirmed_by          UUID,
    accepted_at           TIMESTAMPTZ,
    accepted_by           UUID,
    handover_notes        TEXT,
    cancelled_reason      TEXT,
    parts_total           NUMERIC(14, 2) NOT NULL,
    logistics_charge      NUMERIC(14, 2) NOT NULL,
    subtotal              NUMERIC(14, 2) NOT NULL,
    gst_amount            NUMERIC(14, 2) NOT NULL,
    total                 NUMERIC(14, 2) NOT NULL,
    payment_terms         TEXT,
    delivery_terms        TEXT,
    created_at            TIMESTAMPTZ   NOT NULL,
    created_by            UUID,
    updated_at            TIMESTAMPTZ   NOT NULL,
    updated_by            UUID,
    version               BIGINT        NOT NULL
);

-- One live order per enquiry; a cancelled one can be followed by another.
CREATE UNIQUE INDEX sales_order_live_rfq ON orders.sales_order (rfq_id) WHERE status <> 'CANCELLED';
CREATE INDEX sales_order_customer ON orders.sales_order (customer_id);

-- Locked lines: the quotation's price and the part revision, plus the chosen vendor's cost for staff (ST-19.2).
CREATE TABLE orders.order_line
(
    id                    UUID          NOT NULL PRIMARY KEY,
    order_id              UUID          NOT NULL REFERENCES orders.sales_order (id),
    position              INT           NOT NULL,
    part_id               UUID          NOT NULL,
    part_label            TEXT          NOT NULL,
    part_revision         INT           NOT NULL,
    description           TEXT          NOT NULL,
    quantity              INT           NOT NULL,
    unit_price            NUMERIC(14, 2) NOT NULL,
    gst_percent           NUMERIC(5, 2) NOT NULL,
    lead_time_days        INT           NOT NULL,
    vendor_id             UUID          NOT NULL,
    vendor_unit_cost      NUMERIC(14, 2) NOT NULL,
    vendor_lead_time_days INT           NOT NULL,
    created_at            TIMESTAMPTZ   NOT NULL,
    created_by            UUID,
    updated_at            TIMESTAMPTZ   NOT NULL,
    updated_by            UUID,
    version               BIGINT        NOT NULL,
    UNIQUE (order_id, part_id)
);

-- A purchase order to one vendor (ST-20.2). The vendor knows it by its PO Number and the RFQ's Ref No. only.
CREATE TABLE orders.vendor_po
(
    id                 UUID          NOT NULL PRIMARY KEY,
    po_number          TEXT          NOT NULL UNIQUE,
    order_id           UUID          NOT NULL REFERENCES orders.sales_order (id),
    vendor_id          UUID          NOT NULL,
    ref_no             TEXT          NOT NULL,
    release_no         INT           NOT NULL,
    status             TEXT          NOT NULL CHECK (status IN ('ISSUED', 'ACKNOWLEDGED', 'QUERY_RAISED', 'CANCELLED')),
    due_date           DATE          NOT NULL,
    payment_terms_days INT,
    payment_terms_note TEXT,
    instructions       TEXT,
    total              NUMERIC(14, 2) NOT NULL,
    issued_at          TIMESTAMPTZ   NOT NULL,
    issued_by          UUID          NOT NULL,
    acknowledged_at    TIMESTAMPTZ,
    acknowledged_by    UUID,
    query_text         TEXT,
    query_at           TIMESTAMPTZ,
    query_by           UUID,
    answer_text        TEXT,
    answered_at        TIMESTAMPTZ,
    answered_by        UUID,
    created_at         TIMESTAMPTZ   NOT NULL,
    created_by         UUID,
    updated_at         TIMESTAMPTZ   NOT NULL,
    updated_by         UUID,
    version            BIGINT        NOT NULL
);

CREATE INDEX vendor_po_vendor ON orders.vendor_po (vendor_id);
CREATE INDEX vendor_po_order ON orders.vendor_po (order_id);

-- The order lines on a vendor PO, at the vendor's price, with the engineer's vendor description.
CREATE TABLE orders.vendor_po_line
(
    id             UUID          NOT NULL PRIMARY KEY,
    vendor_po_id   UUID          NOT NULL REFERENCES orders.vendor_po (id),
    order_line_id  UUID          NOT NULL REFERENCES orders.order_line (id),
    part_label     TEXT          NOT NULL,
    part_revision  INT           NOT NULL,
    description    TEXT          NOT NULL,
    material       TEXT,
    quantity       INT           NOT NULL,
    unit_price     NUMERIC(14, 2) NOT NULL,
    lead_time_days INT           NOT NULL
);

-- The anonymised drawings released for the PO's parts, fixed when the PO is issued.
CREATE TABLE orders.vendor_po_file
(
    vendor_po_id UUID NOT NULL REFERENCES orders.vendor_po (id),
    file_id      UUID NOT NULL,
    file_name    TEXT NOT NULL,
    content_type TEXT NOT NULL,
    PRIMARY KEY (vendor_po_id, file_id)
);

-- Finance and payments (EP-23; D-68, D-69). Receipts and costs carry customer_id, payables vendor_id, so the
-- tenant isolation policies (D-63) need no joins.

-- Money received from the client against an order (ST-23.1), entered by Finance (no gateway yet, O-16). Never
-- deleted: a wrong entry is voided with a reason.
CREATE TABLE finance.receipt
(
    id          UUID           NOT NULL PRIMARY KEY,
    order_id    UUID           NOT NULL,
    customer_id UUID           NOT NULL,
    amount      NUMERIC(14, 2) NOT NULL CHECK (amount > 0),
    received_on DATE           NOT NULL,
    method      TEXT           NOT NULL CHECK (method IN ('BANK_TRANSFER', 'CHEQUE', 'UPI', 'CASH', 'OTHER')),
    reference   TEXT           NOT NULL,
    note        TEXT,
    voided_at   TIMESTAMPTZ,
    voided_by   UUID,
    void_reason TEXT,
    created_at  TIMESTAMPTZ    NOT NULL,
    created_by  UUID,
    updated_at  TIMESTAMPTZ    NOT NULL,
    updated_by  UUID,
    version     BIGINT         NOT NULL
);

CREATE INDEX receipt_by_order ON finance.receipt (order_id);

-- Per order: Finance's release for dispatch before full payment (interim for O-05, D-68) and the last payment
-- request sent to the client.
CREATE TABLE finance.order_payment
(
    id                UUID        NOT NULL PRIMARY KEY,
    order_id          UUID        NOT NULL UNIQUE,
    customer_id       UUID        NOT NULL,
    released_at       TIMESTAMPTZ,
    released_by       UUID,
    release_reason    TEXT,
    last_requested_at TIMESTAMPTZ,
    created_at        TIMESTAMPTZ NOT NULL,
    created_by        UUID,
    updated_at        TIMESTAMPTZ NOT NULL,
    updated_by        UUID,
    version           BIGINT      NOT NULL
);

-- Costs of an order besides its vendor POs (ST-23.4): logistics, inspection, material and other, from the
-- partners' invoices; with the vendor POs they give the order's margin. Staff only.
CREATE TABLE finance.order_cost
(
    id          UUID           NOT NULL PRIMARY KEY,
    order_id    UUID           NOT NULL,
    customer_id UUID           NOT NULL,
    kind        TEXT           NOT NULL CHECK (kind IN ('LOGISTICS', 'INSPECTION', 'MATERIAL', 'OTHER')),
    description TEXT           NOT NULL,
    amount      NUMERIC(14, 2) NOT NULL CHECK (amount > 0),
    removed_at  TIMESTAMPTZ,
    removed_by  UUID,
    created_at  TIMESTAMPTZ    NOT NULL,
    created_by  UUID,
    updated_at  TIMESTAMPTZ    NOT NULL,
    updated_by  UUID,
    version     BIGINT         NOT NULL
);

CREATE INDEX order_cost_by_order ON finance.order_cost (order_id);

-- What factoryHub owes a vendor for a PO (ST-23.3): the vendor's invoice, due by the PO's payment terms once the
-- PO's inspection has passed, never tied to the client's payment (FR-PS-20). One live invoice per PO.
CREATE TABLE finance.vendor_payable
(
    id                UUID           NOT NULL PRIMARY KEY,
    vendor_po_id      UUID           NOT NULL,
    order_id          UUID           NOT NULL,
    vendor_id         UUID           NOT NULL,
    invoice_number    TEXT           NOT NULL,
    invoice_date      DATE           NOT NULL,
    taxable_amount    NUMERIC(14, 2) NOT NULL CHECK (taxable_amount > 0),
    gst_amount        NUMERIC(14, 2) NOT NULL CHECK (gst_amount >= 0),
    invoice_file_id   UUID,
    status            TEXT           NOT NULL CHECK (status IN ('SUBMITTED', 'REJECTED', 'PAID')),
    rejected_reason   TEXT,
    paid_on           DATE,
    payment_reference TEXT,
    created_at        TIMESTAMPTZ    NOT NULL,
    created_by        UUID,
    updated_at        TIMESTAMPTZ    NOT NULL,
    updated_by        UUID,
    version           BIGINT         NOT NULL
);

CREATE UNIQUE INDEX vendor_payable_live ON finance.vendor_payable (vendor_po_id) WHERE status <> 'REJECTED';

CALL public.app_isolate('finance.receipt', 'customer_id = public.app_tenant()');
CALL public.app_isolate('finance.order_payment', 'customer_id = public.app_tenant()');
-- Costs and margins are factoryHub's own: no company sees them.
CALL public.app_isolate('finance.order_cost', 'false');
CALL public.app_isolate('finance.vendor_payable', 'vendor_id = public.app_tenant()');

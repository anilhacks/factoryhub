-- Quality and inspection (EP-22; D-64 to D-66). Every table carries order_id (and vendor_po_id where it belongs to
-- one vendor PO) so the tenant isolation policies (D-63) need no joins.

-- The QAP of an order (ST-22.1, ST-22.2): written by Quality, approved by the client. One per order; a change
-- after approval starts a new revision that the client approves again.
CREATE TABLE quality.qap
(
    id               UUID        NOT NULL PRIMARY KEY,
    order_id         UUID        NOT NULL UNIQUE,
    status           TEXT        NOT NULL CHECK (status IN ('DRAFT', 'SENT', 'APPROVED', 'RETURNED')),
    revision         INT         NOT NULL,
    notes            TEXT,
    sent_at          TIMESTAMPTZ,
    sent_by          UUID,
    decided_at       TIMESTAMPTZ,
    decided_by       UUID,
    -- The client's comment when it sends the QAP back.
    client_comment   TEXT,
    created_at       TIMESTAMPTZ NOT NULL,
    created_by       UUID,
    updated_at       TIMESTAMPTZ NOT NULL,
    updated_by       UUID,
    version          BIGINT      NOT NULL
);

-- Hold points of a QAP: raw material, in-process (semi-finished), final. Hub by default (FR-CF-04); the
-- production site only with a recorded reason; TPIA by agency name (O-06 open, D-65).
CREATE TABLE quality.hold_point
(
    id              UUID        NOT NULL PRIMARY KEY,
    qap_id          UUID        NOT NULL REFERENCES quality.qap (id) ON DELETE CASCADE,
    order_id        UUID        NOT NULL,
    kind            TEXT        NOT NULL CHECK (kind IN ('RAW', 'IN_PROCESS', 'FINAL')),
    criteria        TEXT        NOT NULL,
    location        TEXT        NOT NULL CHECK (location IN ('HUB', 'TPIA', 'PRODUCTION_SITE')),
    location_reason TEXT,
    tpia_name       TEXT,
    created_at      TIMESTAMPTZ NOT NULL,
    created_by      UUID,
    updated_at      TIMESTAMPTZ NOT NULL,
    updated_by      UUID,
    version         BIGINT      NOT NULL,
    UNIQUE (qap_id, kind),
    CHECK (location <> 'PRODUCTION_SITE' OR location_reason IS NOT NULL),
    CHECK (location <> 'TPIA' OR tpia_name IS NOT NULL)
);

-- CTQ parameters, each checked at one hold point. With a lower and/or upper limit the measured value decides;
-- without, the inspector judges conformity.
CREATE TABLE quality.ctq_parameter
(
    id            UUID        NOT NULL PRIMARY KEY,
    qap_id        UUID        NOT NULL REFERENCES quality.qap (id) ON DELETE CASCADE,
    order_id      UUID        NOT NULL,
    position      INT         NOT NULL,
    hold_point    TEXT        NOT NULL CHECK (hold_point IN ('RAW', 'IN_PROCESS', 'FINAL')),
    name          TEXT        NOT NULL,
    specification TEXT,
    lower_limit   NUMERIC(14, 4),
    upper_limit   NUMERIC(14, 4),
    unit          TEXT,
    method        TEXT,
    created_at    TIMESTAMPTZ NOT NULL,
    created_by    UUID,
    updated_at    TIMESTAMPTZ NOT NULL,
    updated_by    UUID,
    version       BIGINT      NOT NULL,
    CHECK (lower_limit IS NULL OR upper_limit IS NULL OR lower_limit <= upper_limit)
);

CREATE INDEX ctq_parameter_qap ON quality.ctq_parameter (qap_id, position);

-- One inspection of one hold point on one vendor PO (ST-22.3, ST-22.4). Opened when the vendor reports the stage
-- that carries the hold point; attempt 2, 3 … after rework.
CREATE TABLE quality.inspection
(
    id              UUID        NOT NULL PRIMARY KEY,
    order_id        UUID        NOT NULL,
    vendor_po_id    UUID        NOT NULL,
    hold_point      TEXT        NOT NULL CHECK (hold_point IN ('RAW', 'IN_PROCESS', 'FINAL')),
    attempt         INT         NOT NULL,
    status          TEXT        NOT NULL CHECK (status IN ('REQUESTED', 'SCHEDULED', 'PASSED', 'FAILED')),
    location        TEXT        NOT NULL CHECK (location IN ('HUB', 'TPIA', 'PRODUCTION_SITE')),
    location_reason TEXT,
    tpia_name       TEXT,
    scheduled_on    DATE,
    inspector_id    UUID,
    result_note     TEXT,
    inspected_at    TIMESTAMPTZ,
    inspected_by    UUID,
    created_at      TIMESTAMPTZ NOT NULL,
    created_by      UUID,
    updated_at      TIMESTAMPTZ NOT NULL,
    updated_by      UUID,
    version         BIGINT      NOT NULL,
    UNIQUE (vendor_po_id, hold_point, attempt),
    CHECK (location <> 'PRODUCTION_SITE' OR location_reason IS NOT NULL)
);

CREATE INDEX inspection_order ON quality.inspection (order_id);
CREATE INDEX inspection_status ON quality.inspection (status);

-- A result per CTQ parameter, with the limits copied so a later QAP revision does not change past results.
CREATE TABLE quality.inspection_measurement
(
    id               UUID        NOT NULL PRIMARY KEY,
    inspection_id    UUID        NOT NULL REFERENCES quality.inspection (id) ON DELETE CASCADE,
    order_id         UUID        NOT NULL,
    vendor_po_id     UUID        NOT NULL,
    ctq_parameter_id UUID        NOT NULL,
    position         INT         NOT NULL,
    name             TEXT        NOT NULL,
    specification    TEXT,
    lower_limit      NUMERIC(14, 4),
    upper_limit      NUMERIC(14, 4),
    unit             TEXT,
    measured_value   NUMERIC(14, 4),
    conforming       BOOLEAN     NOT NULL,
    note             TEXT,
    created_at       TIMESTAMPTZ NOT NULL,
    created_by       UUID,
    updated_at       TIMESTAMPTZ NOT NULL,
    updated_by       UUID,
    version          BIGINT      NOT NULL
);

CREATE INDEX inspection_measurement_inspection ON quality.inspection_measurement (inspection_id, position);

-- Photos and measurement reports of an inspection (INSPECTION_EVIDENCE files; staff only).
CREATE TABLE quality.inspection_file
(
    id            UUID        NOT NULL PRIMARY KEY,
    inspection_id UUID        NOT NULL REFERENCES quality.inspection (id) ON DELETE CASCADE,
    order_id      UUID        NOT NULL,
    vendor_po_id  UUID        NOT NULL,
    file_id       UUID        NOT NULL,
    created_at    TIMESTAMPTZ NOT NULL,
    created_by    UUID,
    updated_at    TIMESTAMPTZ NOT NULL,
    updated_by    UUID,
    version       BIGINT      NOT NULL
);

CREATE INDEX inspection_file_inspection ON quality.inspection_file (inspection_id);

CREATE SEQUENCE quality.ncr_number_seq;

-- Non-conformance report, opened by a failed inspection (ST-22.5, D-65). Rework or reject asks for a
-- re-inspection; use-as-is needs the client's concession.
CREATE TABLE quality.ncr
(
    id                 UUID        NOT NULL PRIMARY KEY,
    ncr_number         TEXT        NOT NULL UNIQUE,
    order_id           UUID        NOT NULL,
    vendor_po_id       UUID        NOT NULL,
    inspection_id      UUID        NOT NULL UNIQUE REFERENCES quality.inspection (id),
    hold_point         TEXT        NOT NULL CHECK (hold_point IN ('RAW', 'IN_PROCESS', 'FINAL')),
    description        TEXT        NOT NULL,
    status             TEXT        NOT NULL CHECK (status IN ('OPEN', 'AWAITING_REINSPECTION', 'AWAITING_CLIENT',
                                                                 'CLOSED')),
    disposition        TEXT CHECK (disposition IN ('REWORK', 'REJECT', 'USE_AS_IS')),
    disposition_reason TEXT,
    decided_at         TIMESTAMPTZ,
    decided_by         UUID,
    client_decision    TEXT CHECK (client_decision IN ('ACCEPTED', 'REFUSED')),
    client_comment     TEXT,
    client_decided_at  TIMESTAMPTZ,
    client_decided_by  UUID,
    reinspection_id    UUID,
    outcome            TEXT,
    closed_at          TIMESTAMPTZ,
    created_at         TIMESTAMPTZ NOT NULL,
    created_by         UUID,
    updated_at         TIMESTAMPTZ NOT NULL,
    updated_by         UUID,
    version            BIGINT      NOT NULL
);

CREATE INDEX ncr_order ON quality.ncr (order_id);

-- QC documents of an order (ST-22.6, D-66): a vendor's (QC_DOCUMENT, on its PO) or factoryHub's own
-- (QC_REPORT). Quality verifies each; the client sees only verified ones, through client_file_id when Quality
-- replaced a copy that showed the vendor.
CREATE TABLE quality.qc_document
(
    id             UUID        NOT NULL PRIMARY KEY,
    order_id       UUID        NOT NULL,
    vendor_po_id   UUID,
    kind           TEXT        NOT NULL CHECK (kind IN ('INSPECTION_REPORT', 'MATERIAL_TEST_CERTIFICATE', 'FAI',
                                                         'OTHER')),
    title          TEXT        NOT NULL,
    file_id        UUID        NOT NULL,
    client_file_id UUID,
    source         TEXT        NOT NULL CHECK (source IN ('VENDOR', 'FACTORY_HUB')),
    status         TEXT        NOT NULL CHECK (status IN ('SUBMITTED', 'VERIFIED', 'REJECTED')),
    review_note    TEXT,
    reviewed_at    TIMESTAMPTZ,
    reviewed_by    UUID,
    created_at     TIMESTAMPTZ NOT NULL,
    created_by     UUID,
    updated_at     TIMESTAMPTZ NOT NULL,
    updated_by     UUID,
    version        BIGINT      NOT NULL
);

CREATE INDEX qc_document_order ON quality.qc_document (order_id);

-- The QC document pack sent to the client for approval (ST-22.6). APPROVED is "QC docs approved", one of the
-- dispatch gates (FR-WF-02).
CREATE TABLE quality.qc_pack
(
    id             UUID        NOT NULL PRIMARY KEY,
    order_id       UUID        NOT NULL UNIQUE,
    status         TEXT        NOT NULL CHECK (status IN ('SENT', 'APPROVED', 'RETURNED')),
    sent_at        TIMESTAMPTZ NOT NULL,
    sent_by        UUID,
    decided_at     TIMESTAMPTZ,
    decided_by     UUID,
    client_comment TEXT,
    created_at     TIMESTAMPTZ NOT NULL,
    created_by     UUID,
    updated_at     TIMESTAMPTZ NOT NULL,
    updated_by     UUID,
    version        BIGINT      NOT NULL
);

-- Tenant isolation (D-63): the client of the order, and the vendor of the PO (or of any PO of the order for the
-- QAP, which every vendor of the order works to).
CALL public.app_isolate('quality.qap', 'public.app_order_of_customer(order_id) OR public.app_order_of_vendor(order_id)');
CALL public.app_isolate('quality.hold_point', 'public.app_order_of_customer(order_id) OR public.app_order_of_vendor(order_id)');
CALL public.app_isolate('quality.ctq_parameter', 'public.app_order_of_customer(order_id) OR public.app_order_of_vendor(order_id)');
CALL public.app_isolate('quality.inspection', 'public.app_po_visible(vendor_po_id)');
CALL public.app_isolate('quality.inspection_measurement', 'public.app_po_visible(vendor_po_id)');
CALL public.app_isolate('quality.inspection_file', 'public.app_po_visible(vendor_po_id)');
CALL public.app_isolate('quality.ncr', 'public.app_po_visible(vendor_po_id)');
CALL public.app_isolate('quality.qc_document',
    'public.app_order_of_customer(order_id) OR (vendor_po_id IS NOT NULL AND public.app_po_visible(vendor_po_id))');
CALL public.app_isolate('quality.qc_pack', 'public.app_order_of_customer(order_id) OR public.app_order_of_vendor(order_id)');

-- The client reads the files of its order's verified QC documents (the vendor's file, or Quality's cleaned copy),
-- which belong to the vendor or to factoryHub (D-66).
CREATE FUNCTION public.app_qc_file_of_customer(p_file UUID) RETURNS BOOLEAN
    LANGUAGE sql STABLE SECURITY DEFINER SET search_path = pg_catalog, pg_temp AS
$$ SELECT EXISTS (SELECT 1 FROM quality.qc_document d
                  WHERE d.status = 'VERIFIED' AND public.app_order_of_customer(d.order_id)
                    AND p_file = coalesce(d.client_file_id, d.file_id)) $$;

GRANT EXECUTE ON FUNCTION public.app_qc_file_of_customer(UUID) TO factoryhub_app;

ALTER POLICY tenant_isolation ON docs.file
    USING (public.app_all_tenants() OR tenant_id = public.app_tenant() OR purpose = 'ANONYMISED_DRAWING'
           OR (purpose IN ('QC_DOCUMENT', 'QC_REPORT') AND public.app_qc_file_of_customer(id)));

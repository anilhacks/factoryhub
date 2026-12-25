-- Dispatch and logistics (EP-24; D-70). Every table carries customer_id for the tenant isolation policies (D-63);
-- vendors see none of it.

-- The client's dispatch clearance of an order (ST-24.1): who and when.
CREATE TABLE logistics.dispatch_clearance
(
    id          UUID        NOT NULL PRIMARY KEY,
    order_id    UUID        NOT NULL UNIQUE,
    customer_id UUID        NOT NULL,
    note        TEXT,
    cleared_at  TIMESTAMPTZ NOT NULL,
    cleared_by  UUID        NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL,
    created_by  UUID,
    updated_at  TIMESTAMPTZ NOT NULL,
    updated_by  UUID,
    version     BIGINT      NOT NULL
);

-- The shipment of an order (ST-24.3 to ST-24.5): booked with the logistics partner (by name until O-06) once every
-- dispatch gate passes; one per order in phase 1. FACTORY_HUB scope delivers to the client's works; CLIENT scope
-- to the Hub pick-up point, where the client collects. The ETA includes the inspection buffer.
CREATE TABLE logistics.shipment
(
    id                UUID        NOT NULL PRIMARY KEY,
    order_id          UUID        NOT NULL UNIQUE,
    customer_id       UUID        NOT NULL,
    status            TEXT        NOT NULL CHECK (status IN ('BOOKED', 'PICKED_UP', 'IN_TRANSIT',
                                                             'READY_FOR_COLLECTION', 'DELIVERED')),
    scope             TEXT        NOT NULL CHECK (scope IN ('FACTORY_HUB', 'CLIENT')),
    partner_name      TEXT        NOT NULL,
    docket_number     TEXT,
    eway_bill_number  TEXT,
    delivery_address  TEXT        NOT NULL,
    pickup_on         DATE        NOT NULL,
    transit_days      INT         NOT NULL CHECK (transit_days >= 0),
    buffer_days       INT         NOT NULL CHECK (buffer_days >= 0),
    eta               DATE        NOT NULL,
    delivered_at      TIMESTAMPTZ,
    recipient_name    TEXT,
    grn_number        TEXT,
    pod_note          TEXT,
    created_at        TIMESTAMPTZ NOT NULL,
    created_by        UUID,
    updated_at        TIMESTAMPTZ NOT NULL,
    updated_by        UUID,
    version           BIGINT      NOT NULL
);

-- Each step of the shipment, with the ETA at that time; the note is for staff only.
CREATE TABLE logistics.tracking_event
(
    id          UUID        NOT NULL PRIMARY KEY,
    shipment_id UUID        NOT NULL REFERENCES logistics.shipment (id),
    customer_id UUID        NOT NULL,
    status      TEXT        NOT NULL,
    eta         DATE        NOT NULL,
    note        TEXT,
    occurred_at TIMESTAMPTZ NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL,
    created_by  UUID,
    updated_at  TIMESTAMPTZ NOT NULL,
    updated_by  UUID,
    version     BIGINT      NOT NULL
);

CREATE INDEX tracking_event_by_shipment ON logistics.tracking_event (shipment_id);

-- Proof of delivery files (signature, photo, GRN scan), uploaded by staff; the client may download them.
CREATE TABLE logistics.pod_file
(
    id          UUID        NOT NULL PRIMARY KEY,
    shipment_id UUID        NOT NULL REFERENCES logistics.shipment (id),
    customer_id UUID        NOT NULL,
    kind        TEXT        NOT NULL CHECK (kind IN ('SIGNATURE', 'PHOTO', 'GRN', 'OTHER')),
    file_id     UUID        NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL,
    created_by  UUID,
    updated_at  TIMESTAMPTZ NOT NULL,
    updated_by  UUID,
    version     BIGINT      NOT NULL
);

CALL public.app_isolate('logistics.dispatch_clearance', 'customer_id = public.app_tenant()');
CALL public.app_isolate('logistics.shipment', 'customer_id = public.app_tenant()');
CALL public.app_isolate('logistics.tracking_event', 'customer_id = public.app_tenant()');
CALL public.app_isolate('logistics.pod_file', 'customer_id = public.app_tenant()');

-- The client reads the proof of delivery files of its own shipments, which staff uploaded (D-70).
CREATE FUNCTION public.app_pod_file_of_customer(p_file UUID) RETURNS BOOLEAN
    LANGUAGE sql STABLE SECURITY DEFINER SET search_path = pg_catalog, pg_temp AS
$$ SELECT EXISTS (SELECT 1 FROM logistics.pod_file f
                  WHERE f.file_id = p_file AND f.customer_id = public.app_tenant()) $$;

GRANT EXECUTE ON FUNCTION public.app_pod_file_of_customer(UUID) TO factoryhub_app;

ALTER POLICY tenant_isolation ON docs.file
    USING (public.app_all_tenants() OR tenant_id = public.app_tenant() OR purpose = 'ANONYMISED_DRAWING'
           OR (purpose IN ('QC_DOCUMENT', 'QC_REPORT') AND public.app_qc_file_of_customer(id))
           OR (purpose = 'PROOF_OF_DELIVERY' AND public.app_pod_file_of_customer(id)));

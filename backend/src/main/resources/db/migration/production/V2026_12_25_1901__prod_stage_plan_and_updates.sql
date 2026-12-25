-- Production tracking (EP-21; D-61): the planned and actual date of each stage on a vendor PO, and every update.
-- Stages come from configuration (factoryhub.production.stages); a plan row is stored the first time a PO's
-- plan is changed or a stage is reached.
CREATE TABLE prod.stage_plan
(
    id           UUID        NOT NULL PRIMARY KEY,
    vendor_po_id UUID        NOT NULL,
    order_id     UUID        NOT NULL,
    stage_code   TEXT        NOT NULL,
    planned_date DATE        NOT NULL,
    -- When the stage was reached; cleared when Operations corrects the stage back.
    actual_at    TIMESTAMPTZ,
    created_at   TIMESTAMPTZ NOT NULL,
    created_by   UUID,
    updated_at   TIMESTAMPTZ NOT NULL,
    updated_by   UUID,
    version      BIGINT      NOT NULL,
    UNIQUE (vendor_po_id, stage_code)
);

CREATE INDEX stage_plan_order ON prod.stage_plan (order_id);

-- Every update: a vendor reaching a stage (with an optional note and photo), or Operations correcting the stage.
CREATE TABLE prod.stage_update
(
    id             UUID        NOT NULL PRIMARY KEY,
    vendor_po_id   UUID        NOT NULL,
    order_id       UUID        NOT NULL,
    stage_code     TEXT        NOT NULL,
    kind           TEXT        NOT NULL CHECK (kind IN ('VENDOR', 'CORRECTION')),
    note           TEXT,
    -- PRODUCTION_PHOTO file; staff only.
    photo_file_id  UUID,
    created_at     TIMESTAMPTZ NOT NULL,
    created_by     UUID,
    updated_at     TIMESTAMPTZ NOT NULL,
    updated_by     UUID,
    version        BIGINT      NOT NULL
);

CREATE INDEX stage_update_po ON prod.stage_update (vendor_po_id, created_at);

-- Field audits (D-33): site visits with location checks, GPS and photos (FR-VO-04 to FR-VO-07), scored
-- infrastructure and QMS checklists (FR-VO-07, FR-VO-10, D-35), the pre-qualification report (FR-VO-08),
-- machine checks with calibration (FR-VO-09), certificates with expiry, sample job or FAI (FR-VO-11)
-- and CAPA with a 30-day re-audit (FR-VO-12).

-- Checklist items admins maintain (D-35); each is scored 0 to 5.
CREATE TABLE field_audit.checklist_item
(
    id          UUID        NOT NULL PRIMARY KEY,
    kind        TEXT        NOT NULL CHECK (kind IN ('INFRASTRUCTURE', 'QMS')),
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

INSERT INTO field_audit.checklist_item (id, kind, code, name, description, active, sort_order, created_at, updated_at, version)
VALUES ('01940000-0000-7000-8000-000000000401', 'INFRASTRUCTURE', 'WORKSHOP_LAYOUT', 'Workshop layout',
        'Flow of material, separation of machining, assembly and inspection areas', TRUE, 10, now(), now(), 0),
       ('01940000-0000-7000-8000-000000000402', 'INFRASTRUCTURE', 'FLOOR_SPACE', 'Floor space',
        'Covered area for current and committed work, room for growth', TRUE, 20, now(), now(), 0),
       ('01940000-0000-7000-8000-000000000403', 'INFRASTRUCTURE', 'POWER_BACKUP', 'Power supply and backup',
        'Sanctioned load, generator or inverter backup for critical machines', TRUE, 30, now(), now(), 0),
       ('01940000-0000-7000-8000-000000000404', 'INFRASTRUCTURE', 'MATERIAL_HANDLING', 'Material handling',
        'Cranes, hoists and forklifts suitable for the part weights quoted', TRUE, 40, now(), now(), 0),
       ('01940000-0000-7000-8000-000000000405', 'INFRASTRUCTURE', 'SAFETY', 'Safety compliance',
        'Machine guards, PPE, fire safety, first aid, factory licence displayed', TRUE, 50, now(), now(), 0),
       ('01940000-0000-7000-8000-000000000411', 'QMS', 'OPERATOR_SKILLS', 'Operator skills',
        'Experience and training of machine operators', TRUE, 10, now(), now(), 0),
       ('01940000-0000-7000-8000-000000000412', 'QMS', 'PROGRAMMER_CAPABILITY', 'CNC programming',
        'In-house CNC/CAM programming capability', TRUE, 20, now(), now(), 0),
       ('01940000-0000-7000-8000-000000000413', 'QMS', 'WELDING_CERTIFICATION', 'Welding certification',
        'Certified welders and procedures (ASME, AWS) where welding is offered', TRUE, 30, now(), now(), 0),
       ('01940000-0000-7000-8000-000000000414', 'QMS', 'MEASURING_INSTRUMENTS', 'Measuring instruments',
        'CMM, height gauges, micrometers, bore gauges, with calibration records', TRUE, 40, now(), now(), 0),
       ('01940000-0000-7000-8000-000000000415', 'QMS', 'QC_PROTOCOLS', 'QC inspection protocols',
        'Documented in-process and final inspection, inspection reports, traceability', TRUE, 50, now(), now(), 0);

CREATE TABLE field_audit.audit
(
    id                       UUID          NOT NULL PRIMARY KEY,
    vendor_id                UUID          NOT NULL,
    kind                     TEXT          NOT NULL CHECK (kind IN ('SITE', 'TECHNICAL')),
    status                   TEXT          NOT NULL CHECK (status IN ('SCHEDULED', 'COMPLETED', 'CANCELLED')),
    scheduled_for            TIMESTAMPTZ   NOT NULL,
    auditor_user_id          UUID          NOT NULL,
    agenda                   TEXT,
    -- Location checks (FR-VO-05): does the address agree with each source? NULL = not checked yet.
    address_matches_registration BOOLEAN,
    address_matches_electricity_bill BOOLEAN,
    address_matches_factory_licence BOOLEAN,
    location_note            TEXT,
    gps_latitude             NUMERIC(9, 6),
    gps_longitude            NUMERIC(9, 6),
    gps_accuracy_m           NUMERIC(8, 1),
    gps_captured_at          TIMESTAMPTZ,
    summary                  TEXT,
    outcome                  TEXT CHECK (outcome IN ('VERIFIED', 'FLAGGED', 'REJECTED', 'APPROVED', 'CAPA')),
    outcome_reason           TEXT,
    completed_at             TIMESTAMPTZ,
    completed_by             UUID,
    report_file_id           UUID,
    created_at               TIMESTAMPTZ   NOT NULL,
    created_by               UUID,
    updated_at               TIMESTAMPTZ   NOT NULL,
    updated_by               UUID,
    version                  BIGINT        NOT NULL
);

CREATE INDEX audit_by_vendor ON field_audit.audit (vendor_id, created_at);
CREATE INDEX audit_by_date ON field_audit.audit (scheduled_for) WHERE status = 'SCHEDULED';

CREATE TABLE field_audit.audit_score
(
    id            UUID        NOT NULL PRIMARY KEY,
    audit_id      UUID        NOT NULL REFERENCES field_audit.audit (id),
    item_id       UUID        NOT NULL REFERENCES field_audit.checklist_item (id),
    score         INT         NOT NULL CHECK (score BETWEEN 0 AND 5),
    note          TEXT,
    photo_file_id UUID,
    created_at    TIMESTAMPTZ NOT NULL,
    created_by    UUID,
    updated_at    TIMESTAMPTZ NOT NULL,
    updated_by    UUID,
    version       BIGINT      NOT NULL,
    UNIQUE (audit_id, item_id)
);

-- Time-stamped photos with where they were taken (FR-VO-05).
CREATE TABLE field_audit.evidence_photo
(
    id         UUID          NOT NULL PRIMARY KEY,
    audit_id   UUID          NOT NULL REFERENCES field_audit.audit (id),
    file_id    UUID          NOT NULL,
    caption    TEXT,
    latitude   NUMERIC(9, 6),
    longitude  NUMERIC(9, 6),
    taken_at   TIMESTAMPTZ   NOT NULL,
    created_at TIMESTAMPTZ   NOT NULL,
    created_by UUID,
    updated_at TIMESTAMPTZ   NOT NULL,
    updated_by UUID,
    version    BIGINT        NOT NULL
);

CREATE INDEX evidence_photo_by_audit ON field_audit.evidence_photo (audit_id);

-- Each declared machine as found on the technical audit (FR-VO-09).
CREATE TABLE field_audit.machine_check
(
    id                 UUID        NOT NULL PRIMARY KEY,
    audit_id           UUID        NOT NULL REFERENCES field_audit.audit (id),
    machine_id         UUID        NOT NULL,
    machine_type       TEXT        NOT NULL,
    make               TEXT        NOT NULL,
    model              TEXT,
    present            BOOLEAN     NOT NULL,
    precision_limit    TEXT,
    calibration_status TEXT        CHECK (calibration_status IN ('CALIBRATED', 'DUE_SOON', 'OVERDUE', 'NOT_REQUIRED')),
    calibration_due    DATE,
    note               TEXT,
    due_reminded_at    TIMESTAMPTZ,
    created_at         TIMESTAMPTZ NOT NULL,
    created_by         UUID,
    updated_at         TIMESTAMPTZ NOT NULL,
    updated_by         UUID,
    version            BIGINT      NOT NULL,
    UNIQUE (audit_id, machine_id)
);

-- Certificates seen on the technical audit, with expiry (FR-VO-10).
CREATE TABLE field_audit.certificate
(
    id              UUID        NOT NULL PRIMARY KEY,
    audit_id        UUID        NOT NULL REFERENCES field_audit.audit (id),
    kind            TEXT        NOT NULL CHECK (kind IN ('ISO_9001', 'ASME', 'AWS', 'CALIBRATION', 'OTHER')),
    name            TEXT        NOT NULL,
    file_id         UUID        NOT NULL,
    expires_on      DATE,
    due_reminded_at TIMESTAMPTZ,
    created_at      TIMESTAMPTZ NOT NULL,
    created_by      UUID,
    updated_at      TIMESTAMPTZ NOT NULL,
    updated_by      UUID,
    version         BIGINT      NOT NULL
);

CREATE INDEX certificate_by_audit ON field_audit.certificate (audit_id);

-- A sample job measured against tolerances, or an FAI report accepted instead (FR-VO-11).
CREATE TABLE field_audit.sample_job
(
    id              UUID        NOT NULL PRIMARY KEY,
    audit_id        UUID        NOT NULL UNIQUE REFERENCES field_audit.audit (id),
    mode            TEXT        NOT NULL CHECK (mode IN ('SAMPLE_JOB', 'FAI')),
    description     TEXT        NOT NULL,
    drawing_file_id UUID,
    fai_file_id     UUID,
    created_at      TIMESTAMPTZ NOT NULL,
    created_by      UUID,
    updated_at      TIMESTAMPTZ NOT NULL,
    updated_by      UUID,
    version         BIGINT      NOT NULL
);

CREATE TABLE field_audit.measurement
(
    id              UUID           NOT NULL PRIMARY KEY,
    sample_job_id   UUID           NOT NULL REFERENCES field_audit.sample_job (id) ON DELETE CASCADE,
    characteristic  TEXT           NOT NULL,
    nominal         NUMERIC(14, 4) NOT NULL,
    lower_tolerance NUMERIC(14, 4) NOT NULL CHECK (lower_tolerance <= 0),
    upper_tolerance NUMERIC(14, 4) NOT NULL CHECK (upper_tolerance >= 0),
    measured        NUMERIC(14, 4) NOT NULL,
    sort_order      INT            NOT NULL
);

-- Corrective action requested after a technical audit, with its re-audit due date (FR-VO-12).
CREATE TABLE field_audit.capa
(
    id          UUID        NOT NULL PRIMARY KEY,
    audit_id    UUID        NOT NULL UNIQUE REFERENCES field_audit.audit (id),
    vendor_id   UUID        NOT NULL,
    findings    TEXT        NOT NULL,
    due_on      DATE        NOT NULL,
    status      TEXT        NOT NULL CHECK (status IN ('OPEN', 'CLOSED')),
    reminded_at TIMESTAMPTZ,
    closed_at   TIMESTAMPTZ,
    closed_by   UUID,
    created_at  TIMESTAMPTZ NOT NULL,
    created_by  UUID,
    updated_at  TIMESTAMPTZ NOT NULL,
    updated_by  UUID,
    version     BIGINT      NOT NULL
);

CREATE INDEX capa_open_by_due ON field_audit.capa (due_on) WHERE status = 'OPEN';

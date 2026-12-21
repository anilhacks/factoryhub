-- Identity & access: own user management (D-04), registration links and invitations (D-02),
-- sign-in challenges with OTP by chosen channel (D-03) or TOTP, refresh tokens.

CREATE TABLE iam.user_account
(
    id                    UUID        NOT NULL PRIMARY KEY,
    email                 TEXT        NOT NULL,
    display_name          TEXT        NOT NULL,
    mobile                TEXT,
    audience              TEXT        NOT NULL CHECK (audience IN ('FACTORY_HUB', 'CUSTOMER', 'VENDOR', 'EXTERNAL')),
    tenant_id             UUID,
    status                TEXT        NOT NULL CHECK (status IN ('INVITED', 'PENDING_VERIFICATION', 'ACTIVE', 'DEACTIVATED')),
    password_hash         TEXT,
    email_verified_at     TIMESTAMPTZ,
    mobile_verified_at    TIMESTAMPTZ,
    preferred_otp_channel TEXT        NOT NULL DEFAULT 'EMAIL' CHECK (preferred_otp_channel IN ('EMAIL', 'MOBILE')),
    failed_login_count    INT         NOT NULL DEFAULT 0,
    locked_until          TIMESTAMPTZ,
    otp_locked_until      TIMESTAMPTZ,
    totp_secret_enc       TEXT,
    totp_enabled_at       TIMESTAMPTZ,
    totp_last_step        BIGINT,
    created_at            TIMESTAMPTZ NOT NULL,
    created_by            UUID,
    updated_at            TIMESTAMPTZ NOT NULL,
    updated_by            UUID,
    version               BIGINT      NOT NULL,
    CHECK ((audience IN ('CUSTOMER', 'VENDOR')) = (tenant_id IS NOT NULL) OR audience = 'EXTERNAL')
);

CREATE UNIQUE INDEX user_account_email_unique ON iam.user_account (lower(email));
CREATE INDEX user_account_tenant ON iam.user_account (tenant_id);

CREATE TABLE iam.user_role
(
    user_id    UUID        NOT NULL REFERENCES iam.user_account (id),
    role_code  TEXT        NOT NULL,
    granted_at TIMESTAMPTZ NOT NULL,
    granted_by UUID,
    PRIMARY KEY (user_id, role_code)
);

CREATE INDEX user_role_by_role ON iam.user_role (role_code);

CREATE TABLE iam.invitation
(
    id                 UUID        NOT NULL PRIMARY KEY,
    audience           TEXT        NOT NULL CHECK (audience IN ('CUSTOMER', 'VENDOR')),
    company_name       TEXT        NOT NULL,
    contact_name       TEXT        NOT NULL,
    email              TEXT        NOT NULL,
    mobile             TEXT,
    gstin              TEXT,
    status             TEXT        NOT NULL CHECK (status IN ('SENT', 'OPENED', 'REGISTERED', 'CANCELLED')),
    expires_at         TIMESTAMPTZ NOT NULL,
    invited_by         UUID        NOT NULL REFERENCES iam.user_account (id),
    registered_user_id UUID REFERENCES iam.user_account (id),
    created_at         TIMESTAMPTZ NOT NULL,
    created_by         UUID,
    updated_at         TIMESTAMPTZ NOT NULL,
    updated_by         UUID,
    version            BIGINT      NOT NULL
);

CREATE INDEX invitation_by_email ON iam.invitation (lower(email));
CREATE INDEX invitation_by_audience_status ON iam.invitation (audience, status, created_at);

-- Single-use links. Only the SHA-256 hash of the token is stored (NFR-13).
CREATE TABLE iam.registration_link
(
    id            UUID        NOT NULL PRIMARY KEY,
    token_hash    TEXT        NOT NULL UNIQUE,
    purpose       TEXT        NOT NULL CHECK (purpose IN ('SELF_REGISTRATION', 'INVITATION', 'STAFF_INVITATION', 'PASSWORD_RESET')),
    audience      TEXT        NOT NULL CHECK (audience IN ('FACTORY_HUB', 'CUSTOMER', 'VENDOR')),
    email         TEXT        NOT NULL,
    invitation_id UUID REFERENCES iam.invitation (id),
    user_id       UUID REFERENCES iam.user_account (id),
    expires_at    TIMESTAMPTZ NOT NULL,
    opened_at     TIMESTAMPTZ,
    used_at       TIMESTAMPTZ,
    superseded_at TIMESTAMPTZ,
    created_at    TIMESTAMPTZ NOT NULL
);

CREATE INDEX registration_link_by_email ON iam.registration_link (lower(email), purpose);

-- One sign-in attempt after the password (or sign-up) step: OTP, TOTP or TOTP enrolment.
CREATE TABLE iam.sign_in_challenge
(
    id                 UUID        NOT NULL PRIMARY KEY,
    user_id            UUID        NOT NULL REFERENCES iam.user_account (id),
    kind               TEXT        NOT NULL CHECK (kind IN ('OTP', 'TOTP', 'TOTP_ENROLMENT')),
    channel            TEXT CHECK (channel IN ('EMAIL', 'MOBILE')),
    code_hash          TEXT,
    code_expires_at    TIMESTAMPTZ,
    sends              INT         NOT NULL DEFAULT 0,
    failed_attempts    INT         NOT NULL DEFAULT 0,
    pending_secret_enc TEXT,
    expires_at         TIMESTAMPTZ NOT NULL,
    completed_at       TIMESTAMPTZ,
    created_at         TIMESTAMPTZ NOT NULL
);

CREATE INDEX sign_in_challenge_by_user ON iam.sign_in_challenge (user_id, created_at);

CREATE TABLE iam.refresh_token
(
    id               UUID        NOT NULL PRIMARY KEY,
    user_id          UUID        NOT NULL REFERENCES iam.user_account (id),
    family_id        UUID        NOT NULL,
    token_hash       TEXT        NOT NULL UNIQUE,
    created_at       TIMESTAMPTZ NOT NULL,
    idle_expires_at  TIMESTAMPTZ NOT NULL,
    absolute_expires_at TIMESTAMPTZ NOT NULL,
    rotated_at       TIMESTAMPTZ,
    revoked_at       TIMESTAMPTZ
);

CREATE INDEX refresh_token_by_user ON iam.refresh_token (user_id);
CREATE INDEX refresh_token_by_family ON iam.refresh_token (family_id);

CREATE TABLE iam.recovery_code
(
    id        UUID        NOT NULL PRIMARY KEY,
    user_id   UUID        NOT NULL REFERENCES iam.user_account (id),
    code_hash TEXT        NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    used_at   TIMESTAMPTZ
);

CREATE INDEX recovery_code_by_user ON iam.recovery_code (user_id);

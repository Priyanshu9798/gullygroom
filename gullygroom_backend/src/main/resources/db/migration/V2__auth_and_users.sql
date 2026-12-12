-- ============================================================================
-- GullyGroom Module 02: Authentication, Authorization & User Management Schema
-- ============================================================================

CREATE TABLE users (
    id                  BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    email               VARCHAR(255) NOT NULL,
    mobile_e164         VARCHAR(20)  NULL,
    password_hash       VARCHAR(255) NOT NULL,
    role                VARCHAR(20)  NOT NULL,
    account_status      VARCHAR(30)  NOT NULL,
    email_verified      BOOLEAN      NOT NULL DEFAULT FALSE,
    email_verified_at   TIMESTAMPTZ  NULL,
    mobile_verified     BOOLEAN      NOT NULL DEFAULT FALSE,
    mobile_verified_at  TIMESTAMPTZ  NULL,
    password_changed_at TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    last_login_at       TIMESTAMPTZ  NULL,
    terms_accepted_at   TIMESTAMPTZ  NULL,
    version             BIGINT       NOT NULL DEFAULT 0,
    created_at          TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at          TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_users_email UNIQUE (email),
    CONSTRAINT uq_users_mobile_e164 UNIQUE (mobile_e164),
    CONSTRAINT chk_users_role CHECK (role IN ('CUSTOMER', 'OWNER', 'STAFF', 'ADMIN')),
    CONSTRAINT chk_users_status CHECK (account_status IN (
        'PENDING_VERIFICATION', 'ACTIVE', 'SUSPENDED', 'BANNED', 'DELETED'
    ))
);

CREATE TABLE user_profiles (
    user_id               BIGINT       PRIMARY KEY,
    full_name             VARCHAR(120) NOT NULL,
    reminder_channel      VARCHAR(16)  NOT NULL DEFAULT 'PUSH',
    reminder_lead_minutes INT          NOT NULL DEFAULT 120,
    created_at            TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at            TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_user_profiles_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE RESTRICT,
    CONSTRAINT chk_user_profiles_channel CHECK (reminder_channel IN ('PUSH', 'SMS', 'BOTH', 'OFF')),
    CONSTRAINT chk_user_profiles_lead CHECK (reminder_lead_minutes > 0)
);

CREATE TABLE verification_challenges (
    id                UUID         PRIMARY KEY,
    user_id           BIGINT       NOT NULL,
    purpose           VARCHAR(32)  NOT NULL,
    target_identifier VARCHAR(255) NOT NULL,
    otp_hmac_hash     VARCHAR(128) NOT NULL,
    attempt_count     INT          NOT NULL DEFAULT 0,
    max_attempts      INT          NOT NULL DEFAULT 5,
    expires_at        TIMESTAMPTZ  NOT NULL,
    consumed_at       TIMESTAMPTZ  NULL,
    invalidated_at    TIMESTAMPTZ  NULL,
    created_at        TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_vc_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE RESTRICT,
    CONSTRAINT chk_vc_purpose CHECK (purpose IN ('EMAIL_VERIFICATION', 'MOBILE_VERIFICATION')),
    CONSTRAINT chk_vc_attempts CHECK (attempt_count >= 0 AND max_attempts > 0)
);

CREATE INDEX idx_vc_user_purpose_created
    ON verification_challenges (user_id, purpose, created_at DESC);

CREATE TABLE refresh_sessions (
    id                     UUID         PRIMARY KEY,
    user_id                BIGINT       NOT NULL,
    token_family_id        UUID         NOT NULL,
    token_hash             VARCHAR(128) NOT NULL,
    device_label           VARCHAR(200) NULL,
    ip_address             VARCHAR(64)  NULL,
    expires_at             TIMESTAMPTZ  NOT NULL,
    last_used_at           TIMESTAMPTZ  NULL,
    revoked_at             TIMESTAMPTZ  NULL,
    revocation_reason      VARCHAR(64)  NULL,
    replaced_by_session_id UUID         NULL,
    created_at             TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_rs_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE RESTRICT,
    CONSTRAINT uq_rs_token_hash UNIQUE (token_hash)
);

CREATE INDEX idx_rs_user_id ON refresh_sessions (user_id);
CREATE INDEX idx_rs_family_id ON refresh_sessions (token_family_id);

CREATE TABLE password_reset_tokens (
    id             UUID         PRIMARY KEY,
    user_id        BIGINT       NOT NULL,
    token_hash     VARCHAR(128) NOT NULL,
    expires_at     TIMESTAMPTZ  NOT NULL,
    consumed_at    TIMESTAMPTZ  NULL,
    invalidated_at TIMESTAMPTZ  NULL,
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_prt_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE RESTRICT,
    CONSTRAINT uq_prt_token_hash UNIQUE (token_hash)
);

CREATE INDEX idx_prt_user_created ON password_reset_tokens (user_id, created_at DESC);

CREATE TABLE staff_invitations (
    id                 UUID         PRIMARY KEY,
    email              VARCHAR(255) NOT NULL,
    invited_by_user_id BIGINT       NOT NULL,
    role               VARCHAR(20)  NOT NULL DEFAULT 'STAFF',
    shop_id            BIGINT       NULL,
    token_hash         VARCHAR(128) NOT NULL,
    status             VARCHAR(20)  NOT NULL,
    expires_at         TIMESTAMPTZ  NOT NULL,
    accepted_user_id   BIGINT       NULL,
    accepted_at        TIMESTAMPTZ  NULL,
    created_at         TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_si_invited_by FOREIGN KEY (invited_by_user_id) REFERENCES users (id) ON DELETE RESTRICT,
    CONSTRAINT fk_si_accepted_user FOREIGN KEY (accepted_user_id) REFERENCES users (id) ON DELETE RESTRICT,
    CONSTRAINT uq_si_token_hash UNIQUE (token_hash),
    CONSTRAINT chk_si_role CHECK (role = 'STAFF'),
    CONSTRAINT chk_si_status CHECK (status IN ('PENDING', 'ACCEPTED', 'REVOKED', 'EXPIRED'))
);

CREATE INDEX idx_si_email_status ON staff_invitations (email, status);

CREATE TABLE auth_audit_events (
    id                BIGINT       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id           BIGINT       NULL,
    event_type        VARCHAR(64)  NOT NULL,
    outcome           VARCHAR(16)  NOT NULL,
    identifier_masked VARCHAR(255) NULL,
    ip_address        VARCHAR(64)  NULL,
    user_agent        VARCHAR(255) NULL,
    correlation_id    VARCHAR(64)  NULL,
    detail            VARCHAR(255) NULL,
    created_at        TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_aae_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE RESTRICT,
    CONSTRAINT chk_aae_outcome CHECK (outcome IN ('SUCCESS', 'FAILURE', 'BLOCKED'))
);

CREATE INDEX idx_aae_user_created ON auth_audit_events (user_id, created_at DESC);

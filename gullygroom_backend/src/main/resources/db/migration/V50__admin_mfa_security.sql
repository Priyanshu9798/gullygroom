-- V50: Application-level Administrator TOTP MFA, recovery codes, allowlisting, and MFA session tracking

CREATE TABLE IF NOT EXISTS admin_mfa_credentials (
    user_id BIGINT PRIMARY KEY REFERENCES user_accounts(id) ON DELETE CASCADE,
    encrypted_secret TEXT NOT NULL,
    enabled BOOLEAN NOT NULL DEFAULT FALSE,
    enrolled_at TIMESTAMPTZ,
    last_used_step BIGINT NOT NULL DEFAULT -1,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS admin_mfa_recovery_codes (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES user_accounts(id) ON DELETE CASCADE,
    code_hash VARCHAR(128) NOT NULL,
    used_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_admin_mfa_recovery_codes_user_id
    ON admin_mfa_recovery_codes(user_id);

CREATE TABLE IF NOT EXISTS admin_allowlist (
    email VARCHAR(255) PRIMARY KEY,
    added_by_user_id BIGINT REFERENCES user_accounts(id) ON DELETE SET NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

ALTER TABLE refresh_sessions
    ADD COLUMN IF NOT EXISTS mfa_verified BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN IF NOT EXISTS mfa_verified_at TIMESTAMPTZ;

CREATE TABLE admin_mfa_replacement_challenges (
    id UUID PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    session_id UUID NOT NULL REFERENCES refresh_sessions(id) ON DELETE CASCADE,
    pending_encrypted_secret VARCHAR(512) NOT NULL,
    recovery_code_hash VARCHAR(255),
    credential_version BIGINT NOT NULL DEFAULT 0,
    expires_at TIMESTAMPTZ NOT NULL,
    attempts INT NOT NULL DEFAULT 0,
    consumed_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT chk_mfa_replacement_auth CHECK (recovery_code_hash IS NOT NULL OR recovery_code_hash IS NULL)
);
CREATE INDEX idx_admin_mfa_replacement_user_active
    ON admin_mfa_replacement_challenges(user_id, expires_at)
    WHERE consumed_at IS NULL;

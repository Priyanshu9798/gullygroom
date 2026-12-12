-- ============================================================================
-- GullyGroom Module 01: Foundation Schema Migration
-- ============================================================================
-- Planned PostgreSQL Conventions for Module 02+:
--   1. Primary keys: BIGINT GENERATED ALWAYS AS IDENTITY (internal joins)
--      or UUID (external-facing idempotency/booking references where needed).
--   2. Timestamps: Always TIMESTAMPTZ stored in UTC.
--   3. Monetary values: BIGINT in minor currency units (paise; 1 INR = 100 paise).
--      Never use FLOAT/DOUBLE for prices, totals, taxes, or refunds.
--   4. Deletion policy: Soft-delete / explicit status enums (ON DELETE RESTRICT
--      for financial/booking foreign keys).
--   5. Appointment overlap prevention: Evaluate PostgreSQL EXCLUDE USING gist
--      with tstzrange(start_at, occupied_end, '[)') on active staff & chair
--      reservations in the booking module.
-- ============================================================================

CREATE TABLE IF NOT EXISTS app_metadata (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    meta_key    VARCHAR(100) NOT NULL,
    meta_value  VARCHAR(255) NOT NULL,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at  TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_app_metadata_key UNIQUE (meta_key)
);

INSERT INTO app_metadata (meta_key, meta_value)
VALUES ('schema.foundation.version', 'module-01')
ON CONFLICT (meta_key) DO NOTHING;

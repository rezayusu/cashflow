-- =========================================================================
-- CASHFLOW Secure Authentication — Backward-Compatible PostgreSQL Migration
-- Aman dijalankan pada database existing:
-- - Tidak menghapus tabel atau kolom lama
-- - Tidak mengubah ID user existing
-- - User lama otomatis dianggap sudah terverifikasi (ACTIVE)
-- =========================================================================

BEGIN;

ALTER TABLE users
    ADD COLUMN IF NOT EXISTS status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    ADD COLUMN IF NOT EXISTS email_verified BOOLEAN NOT NULL DEFAULT TRUE,
    ADD COLUMN IF NOT EXISTS pending_email VARCHAR(150),
    ADD COLUMN IF NOT EXISTS failed_login_attempts INT NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS locked_until TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS last_login_at TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW();

CREATE UNIQUE INDEX IF NOT EXISTS uq_users_email_lower
    ON users (LOWER(email))
    WHERE email IS NOT NULL AND email <> '';

CREATE TABLE IF NOT EXISTS auth_tokens (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    token_type VARCHAR(30) NOT NULL,         -- EMAIL_VERIFY | PASSWORD_RESET | EMAIL_CHANGE
    token_hash VARCHAR(64) NOT NULL UNIQUE,  -- SHA-256 hex digest (token asli tidak disimpan)
    target_email VARCHAR(150),
    expires_at TIMESTAMPTZ NOT NULL,
    used_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_auth_tokens_user_type
    ON auth_tokens (user_id, token_type);

CREATE INDEX IF NOT EXISTS idx_auth_tokens_expires
    ON auth_tokens (expires_at);

COMMIT;

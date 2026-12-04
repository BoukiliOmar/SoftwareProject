-- Yallah Nsafro — PostgreSQL schema (PostgreSQL 14+; works on Neon, Supabase or a local server).
-- Applied automatically by the backend at startup (com.yallahnsafro.db.Database). Every statement is
-- idempotent, so running it again is safe.

-- ── Accounts ────────────────────────────────────────────────────────────────
-- Passwords are NEVER stored: only a salted PBKDF2-HMAC-SHA256 hash (see auth/PasswordHasher.java).
CREATE TABLE IF NOT EXISTS app_users (
    id             UUID          PRIMARY KEY,
    email          VARCHAR(254)  NOT NULL UNIQUE,          -- always stored lower-case
    display_name   VARCHAR(100)  NOT NULL,
    password_hash  VARCHAR(255)  NOT NULL,
    role           VARCHAR(20)   NOT NULL DEFAULT 'TRAVELER'
                   CHECK (role IN ('TRAVELER', 'SUPPORT', 'ADMIN')),
    enabled        BOOLEAN       NOT NULL DEFAULT TRUE,
    failed_logins  INTEGER       NOT NULL DEFAULT 0,
    locked_until   TIMESTAMPTZ,
    created_at     TIMESTAMPTZ   NOT NULL DEFAULT now(),
    last_login_at  TIMESTAMPTZ
);

-- ── Sessions ────────────────────────────────────────────────────────────────
-- The browser holds a random 256-bit token in an HttpOnly cookie; only its SHA-256 is stored here,
-- so a leaked database copy cannot be used to log in as anyone.
CREATE TABLE IF NOT EXISTS user_sessions (
    token_hash    CHAR(64)      PRIMARY KEY,
    user_id       UUID          NOT NULL REFERENCES app_users(id) ON DELETE CASCADE,
    created_at    TIMESTAMPTZ   NOT NULL,
    last_seen_at  TIMESTAMPTZ   NOT NULL,
    expires_at    TIMESTAMPTZ   NOT NULL,
    ip            VARCHAR(64),
    user_agent    VARCHAR(255)
);
CREATE INDEX IF NOT EXISTS user_sessions_user_idx    ON user_sessions (user_id);
CREATE INDEX IF NOT EXISTS user_sessions_expires_idx ON user_sessions (expires_at);

-- ── Audit trail (logins, sign-ups, role and status changes) ─────────────────
CREATE TABLE IF NOT EXISTS audit_events (
    id         BIGSERIAL     PRIMARY KEY,
    at         TIMESTAMPTZ   NOT NULL DEFAULT now(),
    actor_id   UUID,
    action     VARCHAR(40)   NOT NULL,
    target_id  UUID,
    ip         VARCHAR(64),
    detail     VARCHAR(500)
);
CREATE INDEX IF NOT EXISTS audit_events_at_idx ON audit_events (at DESC);

-- ── Data fetched from the travel APIs (Duffel flights, LiteAPI hotels) ──────
-- Normalized responses are cached for a short time: it saves provider quota and makes repeat
-- searches instant. Flight offers expire quickly at Duffel, so their TTL is short.
CREATE TABLE IF NOT EXISTS provider_cache (
    cache_key   CHAR(64)      PRIMARY KEY,                -- SHA-256 of the normalized search
    provider    VARCHAR(20)   NOT NULL,                   -- 'duffel' | 'liteapi'
    kind        VARCHAR(10)   NOT NULL,                   -- 'flights' | 'hotels'
    request     JSONB         NOT NULL,
    response    JSONB         NOT NULL,
    fetched_at  TIMESTAMPTZ   NOT NULL,
    expires_at  TIMESTAMPTZ   NOT NULL
);
CREATE INDEX IF NOT EXISTS provider_cache_expires_idx ON provider_cache (expires_at);

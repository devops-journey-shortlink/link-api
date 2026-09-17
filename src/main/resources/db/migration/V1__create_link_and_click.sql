-- V1 — tables `link` and `click` exactly as specified in IRD-001 section 3.
--
-- Flyway owns this schema. Hibernate's ddl-auto is `none` and no statement is ever run
-- against an environment by hand (IRD-001 section 10). This file is immutable once it has
-- been applied anywhere: a change to the schema is a NEW versioned file, never an edit here.
--
-- Idempotency: Flyway records a checksum per applied version, so a second `docker compose up`
-- is a no-op. The IF NOT EXISTS clauses are belt and braces for a hand-restored database.

CREATE TABLE IF NOT EXISTS link (
    id                UUID         PRIMARY KEY,
    -- VARCHAR(10) rather than CHAR(7): APP_CODE_LENGTH is configuration, so the column must
    -- tolerate a longer code without a migration. The validation regex bounds it at 10.
    code              VARCHAR(10)  NOT NULL UNIQUE,
    -- TEXT, not VARCHAR(255): real campaign URLs carry long tracking parameters.
    original_url      TEXT         NOT NULL,
    label             VARCHAR(50),
    -- Soft delete. A retired code is never reissued, so a published link can never be
    -- pointed somewhere new (IRD-001 decision 7).
    is_active         BOOLEAN      NOT NULL DEFAULT true,
    expires_at        TIMESTAMPTZ,
    -- SHA-256 hex of the manage token, never the token itself. A database dump must not
    -- hand an attacker control of every link (IRD-001 section 3).
    manage_token_hash CHAR(64)     NOT NULL,
    created_at        TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS click (
    -- BIGSERIAL, not UUID: never exposed externally and written constantly, so sequential
    -- keys append to the end of the index instead of fragmenting it.
    id          BIGSERIAL    PRIMARY KEY,
    -- A real foreign key: the no-foreign-key rule applies across service boundaries, and
    -- both tables belong to this one service (IRD-001 decision 8).
    link_id     UUID         NOT NULL REFERENCES link(id) ON DELETE CASCADE,
    clicked_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    user_agent  VARCHAR(512),
    -- SHA-256 over the client IP plus APP_IP_HASH_SALT. An IP address is personal data;
    -- a hash still supports distinct-visitor counting (IRD-001 section 3, NFR-7).
    ip_hash     CHAR(64)
);

-- Serves the stats query (link_id filtered, clicked_at ranged and ordered) and the
-- retention job's scan. No second index on `code` is needed: the UNIQUE constraint above
-- already creates one, and that is the hot-path lookup.
CREATE INDEX IF NOT EXISTS idx_click_link_time ON click (link_id, clicked_at);

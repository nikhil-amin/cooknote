-- Feature 016: the sign-in and admin-retry limits are kept in the database, so they hold across
-- restarts and across several copies of the app (AWS Lambda runs as many copies as it needs).
--
-- One row per counted event. Keys are SHA-256 hashes, so no username or client address is stored.
-- Rows older than the longest window are deleted as new ones are written.

CREATE TABLE throttle_event (
    id          bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    kind        varchar(20) NOT NULL,
    key_hash    bytea       NOT NULL,
    occurred_at timestamptz NOT NULL,
    CONSTRAINT throttle_event_kind_ck CHECK (kind IN ('LOGIN_FAILURE', 'LOGIN_BLOCK', 'ADMIN_RETRY')),
    CONSTRAINT throttle_event_key_hash_ck CHECK (octet_length(key_hash) = 32)
);

CREATE INDEX throttle_event_key_idx ON throttle_event (key_hash, kind, occurred_at);
CREATE INDEX throttle_event_occurred_at_idx ON throttle_event (occurred_at);

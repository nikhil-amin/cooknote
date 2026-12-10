-- Feature 002: user accounts (specs/002-accounts-auth/data-model.md, entity user_account).
--
-- Usernames are stored as typed. Case-insensitive uniqueness comes from the unique index on
-- lower(username), which is also the lookup index for login and availability checks (FR-006,
-- SC-006). The role check allows only USER; the admin feature widens it (FR-003).

CREATE TABLE user_account (
    id            uuid         NOT NULL,
    username      varchar(30)  NOT NULL,
    password_hash varchar(255) NOT NULL,
    role          varchar(16)  NOT NULL,
    created_at    timestamptz  NOT NULL,
    version       bigint       NOT NULL DEFAULT 0,
    CONSTRAINT user_account_pkey PRIMARY KEY (id),
    CONSTRAINT user_account_username_format_ck CHECK (username ~ '^[A-Za-z0-9_]{3,30}$'),
    CONSTRAINT user_account_role_ck CHECK (role IN ('USER'))
);

CREATE UNIQUE INDEX user_account_username_lower_uq ON user_account (lower(username));

-- Feature 009: admin area (specs/009-admin-area/data-model.md).
--
-- Widens the account role and the attempt trigger checks, adds the index behind the administrator's
-- submission lists, and creates the append-only audit log. The audit log has no foreign keys, so an
-- entry outlives the account or submission it names (FR-019).

ALTER TABLE user_account DROP CONSTRAINT user_account_role_ck;
ALTER TABLE user_account ADD CONSTRAINT user_account_role_ck CHECK (role IN ('USER', 'ADMIN'));

ALTER TABLE submission DROP CONSTRAINT submission_next_trigger_ck;
ALTER TABLE submission ADD CONSTRAINT submission_next_trigger_ck
    CHECK (next_attempt_trigger IN ('SUBMISSION', 'OWNER_RETRY', 'RECOVERY', 'ADMIN_RETRY'));

ALTER TABLE analysis_attempt DROP CONSTRAINT analysis_attempt_trigger_ck;
ALTER TABLE analysis_attempt ADD CONSTRAINT analysis_attempt_trigger_ck
    CHECK (trigger IN ('SUBMISSION', 'OWNER_RETRY', 'RECOVERY', 'ADMIN_RETRY'));

-- One status at a time, newest status change first (research R8).
CREATE INDEX submission_status_changed_idx ON submission (status, status_changed_at DESC, id DESC);

CREATE TABLE audit_entry (
    id          uuid        NOT NULL,
    occurred_at timestamptz NOT NULL,
    actor_kind  varchar(16) NOT NULL,
    actor_id    uuid,
    action      varchar(32) NOT NULL,
    target_type varchar(16),
    target_id   uuid,
    outcome     varchar(16) NOT NULL,
    reason      varchar(40),
    CONSTRAINT audit_entry_pkey PRIMARY KEY (id),
    CONSTRAINT audit_entry_actor_kind_ck CHECK (actor_kind IN ('ADMIN', 'BOOTSTRAP')),
    CONSTRAINT audit_entry_action_ck CHECK (action IN (
        'ADMIN_CREATED', 'SIGN_IN', 'SIGN_OUT', 'PASSWORD_CHANGED', 'SUBMISSION_VIEWED', 'RETRY_REQUESTED')),
    CONSTRAINT audit_entry_target_type_ck CHECK (target_type IN ('SUBMISSION', 'ACCOUNT')),
    CONSTRAINT audit_entry_outcome_ck CHECK (outcome IN ('SUCCESS', 'REFUSED')),
    CONSTRAINT audit_entry_actor_ck CHECK ((actor_kind = 'ADMIN') = (actor_id IS NOT NULL)),
    CONSTRAINT audit_entry_target_ck CHECK ((target_type IS NULL) = (target_id IS NULL)),
    CONSTRAINT audit_entry_reason_ck CHECK ((outcome = 'REFUSED') = (reason IS NOT NULL)),
    -- An error code, never free text.
    CONSTRAINT audit_entry_reason_format_ck CHECK (reason ~ '^[A-Z_]{1,40}$')
);

-- For the operator's queries.
CREATE INDEX audit_entry_occurred_idx ON audit_entry (occurred_at DESC);

CREATE FUNCTION audit_entry_append_only() RETURNS trigger
    LANGUAGE plpgsql AS
$$
BEGIN
    RAISE EXCEPTION 'audit_entry is append-only' USING ERRCODE = 'integrity_constraint_violation';
END;
$$;

CREATE TRIGGER audit_entry_append_only
    BEFORE UPDATE OR DELETE ON audit_entry
    FOR EACH ROW
EXECUTE FUNCTION audit_entry_append_only();

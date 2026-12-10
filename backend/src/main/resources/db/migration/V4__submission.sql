-- Feature 003: AI recipe submissions and analysis attempts
-- (specs/003-ai-recipe-creation/data-model.md, entities submission and analysis_attempt).
--
-- The submission row is the analysis job (ADR-0007): claims use FOR UPDATE SKIP LOCKED,
-- completions are fenced by attempt_count, and recovery uses lease_expires_at. The original
-- text and the owner can never change (BR-07, research R15). Rows go with their account
-- through ON DELETE CASCADE (FR-029, ADR-0011).

CREATE TABLE submission (
    id                        uuid         NOT NULL,
    owner_id                  uuid         NOT NULL,
    original_text             text         NOT NULL,
    status                    varchar(20)  NOT NULL,
    created_at                timestamptz  NOT NULL,
    status_changed_at         timestamptz  NOT NULL,
    attempt_count             integer      NOT NULL DEFAULT 0,
    retry_count               integer      NOT NULL DEFAULT 0,
    recovery_count            integer      NOT NULL DEFAULT 0,
    next_attempt_trigger      varchar(20)  NOT NULL,
    next_attempt_triggered_by uuid,
    lease_expires_at          timestamptz,
    last_failed_at            timestamptz,
    last_failure_category     varchar(30),
    draft                     jsonb,
    CONSTRAINT submission_pkey PRIMARY KEY (id),
    CONSTRAINT submission_owner_fk FOREIGN KEY (owner_id) REFERENCES user_account (id) ON DELETE CASCADE,
    CONSTRAINT submission_text_length_ck CHECK (char_length(original_text) BETWEEN 1 AND 10000),
    CONSTRAINT submission_status_ck
        CHECK (status IN ('PENDING_ANALYSIS', 'PROCESSING', 'FAILED', 'ANALYSIS_READY', 'SAVED')),
    CONSTRAINT submission_next_trigger_ck
        CHECK (next_attempt_trigger IN ('SUBMISSION', 'OWNER_RETRY', 'RECOVERY')),
    CONSTRAINT submission_counts_ck CHECK (attempt_count >= 0 AND retry_count >= 0 AND recovery_count >= 0),
    CONSTRAINT submission_lease_ck CHECK ((status = 'PROCESSING') = (lease_expires_at IS NOT NULL)),
    CONSTRAINT submission_draft_ck CHECK (status NOT IN ('ANALYSIS_READY', 'SAVED') OR draft IS NOT NULL),
    CONSTRAINT submission_failure_ck
        CHECK (status <> 'FAILED' OR (last_failed_at IS NOT NULL AND last_failure_category IS NOT NULL)),
    CONSTRAINT submission_failure_category_ck CHECK (last_failure_category IS NULL OR last_failure_category IN (
        'EMPTY_RESPONSE', 'MALFORMED_OUTPUT', 'UNEXPECTED_FORMAT', 'SCHEMA_VIOLATION', 'RULE_VIOLATION',
        'PROVIDER_ERROR', 'RATE_LIMITED', 'TIMEOUT', 'INTERRUPTED', 'UNEXPECTED_ERROR'))
);

-- The user's list of open submissions, newest first (FR-020), and the cascade from user_account.
CREATE INDEX submission_owner_open_idx ON submission (owner_id, created_at DESC) WHERE status <> 'SAVED';
-- Ownership lookups and the cascade for saved rows.
CREATE INDEX submission_owner_idx ON submission (owner_id);
-- Claim: oldest pending first.
CREATE INDEX submission_pending_idx ON submission (created_at) WHERE status = 'PENDING_ANALYSIS';
-- Recovery: expired leases.
CREATE INDEX submission_lease_idx ON submission (lease_expires_at) WHERE status = 'PROCESSING';

-- The original text and the owner are immutable, whatever a future statement tries (research R15).
CREATE FUNCTION submission_immutable_columns() RETURNS trigger
    LANGUAGE plpgsql AS
$$
BEGIN
    IF NEW.original_text IS DISTINCT FROM OLD.original_text THEN
        RAISE EXCEPTION 'submission.original_text is immutable' USING ERRCODE = 'integrity_constraint_violation';
    END IF;
    IF NEW.owner_id IS DISTINCT FROM OLD.owner_id THEN
        RAISE EXCEPTION 'submission.owner_id is immutable' USING ERRCODE = 'integrity_constraint_violation';
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER submission_immutable_columns
    BEFORE UPDATE ON submission
    FOR EACH ROW
EXECUTE FUNCTION submission_immutable_columns();

CREATE TABLE analysis_attempt (
    submission_id    uuid          NOT NULL,
    attempt_no       integer       NOT NULL,
    trigger          varchar(20)   NOT NULL,
    triggered_by     uuid,
    started_at       timestamptz   NOT NULL,
    finished_at      timestamptz,
    outcome          varchar(20)   NOT NULL,
    failure_category varchar(30),
    failure_detail   varchar(1000),
    CONSTRAINT analysis_attempt_pkey PRIMARY KEY (submission_id, attempt_no),
    CONSTRAINT analysis_attempt_submission_fk
        FOREIGN KEY (submission_id) REFERENCES submission (id) ON DELETE CASCADE,
    CONSTRAINT analysis_attempt_trigger_ck CHECK (trigger IN ('SUBMISSION', 'OWNER_RETRY', 'RECOVERY')),
    CONSTRAINT analysis_attempt_outcome_ck
        CHECK (outcome IN ('IN_PROGRESS', 'SUCCEEDED', 'FAILED', 'INTERRUPTED')),
    CONSTRAINT analysis_attempt_finished_ck CHECK ((outcome = 'IN_PROGRESS') = (finished_at IS NULL)),
    CONSTRAINT analysis_attempt_category_required_ck
        CHECK (outcome NOT IN ('FAILED', 'INTERRUPTED') OR failure_category IS NOT NULL),
    CONSTRAINT analysis_attempt_category_ck CHECK (failure_category IS NULL OR failure_category IN (
        'EMPTY_RESPONSE', 'MALFORMED_OUTPUT', 'UNEXPECTED_FORMAT', 'SCHEMA_VIOLATION', 'RULE_VIOLATION',
        'PROVIDER_ERROR', 'RATE_LIMITED', 'TIMEOUT', 'INTERRUPTED', 'UNEXPECTED_ERROR'))
);

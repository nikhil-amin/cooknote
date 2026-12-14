-- Feature 012: live recipe analysis (specs/012-live-ai-analyzer/data-model.md).
--
-- analysis_usage records what every attempt that reached an analyzer used and cost. It is kept
-- apart from analysis_attempt because attempts go with their submission, while the monthly budget
-- and the daily limit must not be reset by deleting recipes or accounts (research R7). It holds no
-- recipe text and no AI output; deleting the submission or the account only clears the links.

CREATE TABLE analysis_usage (
    id                        bigint        GENERATED ALWAYS AS IDENTITY,
    user_id                   uuid,
    submission_id             uuid,
    attempt_no                integer,
    trigger                   varchar(20)   NOT NULL,
    counts_toward_daily_limit boolean       NOT NULL,
    started_at                timestamptz   NOT NULL,
    finished_at               timestamptz,
    model                     varchar(100)  NOT NULL,
    prompt_version            varchar(50)   NOT NULL,
    input_tokens              integer       NOT NULL,
    output_tokens             integer       NOT NULL,
    usage_estimated           boolean       NOT NULL,
    input_price_per_mtok      numeric(10,4) NOT NULL,
    output_price_per_mtok     numeric(10,4) NOT NULL,
    estimated_cost_usd        numeric(12,6) NOT NULL,
    CONSTRAINT analysis_usage_pkey PRIMARY KEY (id),
    CONSTRAINT analysis_usage_user_fk FOREIGN KEY (user_id) REFERENCES user_account (id) ON DELETE SET NULL,
    CONSTRAINT analysis_usage_attempt_fk FOREIGN KEY (submission_id, attempt_no)
        REFERENCES analysis_attempt (submission_id, attempt_no) ON DELETE SET NULL,
    CONSTRAINT analysis_usage_attempt_uq UNIQUE (submission_id, attempt_no),
    CONSTRAINT analysis_usage_link_ck CHECK ((submission_id IS NULL) = (attempt_no IS NULL)),
    CONSTRAINT analysis_usage_trigger_ck
        CHECK (trigger IN ('SUBMISSION', 'OWNER_RETRY', 'RECOVERY', 'ADMIN_RETRY')),
    CONSTRAINT analysis_usage_counted_ck
        CHECK (counts_toward_daily_limit = (trigger IN ('SUBMISSION', 'OWNER_RETRY'))),
    CONSTRAINT analysis_usage_amounts_ck
        CHECK (input_tokens >= 0 AND output_tokens >= 0 AND estimated_cost_usd >= 0)
);

-- The daily count and the time the next analysis becomes possible (research R8, R18).
CREATE INDEX analysis_usage_daily_idx ON analysis_usage (user_id, started_at) WHERE counts_toward_daily_limit;
-- The month's spend and the dashboard (research R8, R14).
CREATE INDEX analysis_usage_started_idx ON analysis_usage (started_at);

-- Three new failure categories: a provider refusal and the two limits (data-model.md).
ALTER TABLE submission DROP CONSTRAINT submission_failure_category_ck;
ALTER TABLE submission ADD CONSTRAINT submission_failure_category_ck
    CHECK (last_failure_category IS NULL OR last_failure_category IN (
        'EMPTY_RESPONSE', 'MALFORMED_OUTPUT', 'UNEXPECTED_FORMAT', 'SCHEMA_VIOLATION', 'RULE_VIOLATION',
        'PROVIDER_ERROR', 'RATE_LIMITED', 'TIMEOUT', 'INTERRUPTED', 'UNEXPECTED_ERROR',
        'REFUSED', 'BUDGET_REACHED', 'DAILY_LIMIT_REACHED'));

ALTER TABLE analysis_attempt DROP CONSTRAINT analysis_attempt_category_ck;
ALTER TABLE analysis_attempt ADD CONSTRAINT analysis_attempt_category_ck
    CHECK (failure_category IS NULL OR failure_category IN (
        'EMPTY_RESPONSE', 'MALFORMED_OUTPUT', 'UNEXPECTED_FORMAT', 'SCHEMA_VIOLATION', 'RULE_VIOLATION',
        'PROVIDER_ERROR', 'RATE_LIMITED', 'TIMEOUT', 'INTERRUPTED', 'UNEXPECTED_ERROR',
        'REFUSED', 'BUDGET_REACHED', 'DAILY_LIMIT_REACHED'));

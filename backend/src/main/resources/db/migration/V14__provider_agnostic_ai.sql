-- Feature 013: any language model through Spring AI (specs/013-provider-agnostic-ai/data-model.md).
--
-- Each usage row names the analyzer it went to, so "sent to a live provider" no longer depends on
-- the model's name. Feature 012 had only two analyzers, so older rows are filled in exactly.

ALTER TABLE analysis_usage ADD COLUMN provider varchar(50);
UPDATE analysis_usage SET provider = CASE WHEN model = 'fake' THEN 'fake' ELSE 'anthropic' END;
ALTER TABLE analysis_usage ALTER COLUMN provider SET NOT NULL;
ALTER TABLE analysis_usage ADD CONSTRAINT analysis_usage_provider_ck CHECK (provider ~ '^[a-z0-9-]{1,50}$');

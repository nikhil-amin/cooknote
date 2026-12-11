-- Feature 005: publishing and Explore (specs/005-publishing-explore/data-model.md "Migration V7",
-- research R2 and R8).
--
-- Every existing recipe becomes Private through the column default (FR-001). A recipe has a
-- published time exactly while it is Public (FR-003).

ALTER TABLE recipe
    ADD COLUMN visibility   varchar(10) NOT NULL DEFAULT 'PRIVATE',
    ADD COLUMN published_at timestamptz,
    ADD CONSTRAINT recipe_visibility_ck CHECK (visibility IN ('PRIVATE', 'PUBLIC')),
    ADD CONSTRAINT recipe_published_at_ck CHECK ((visibility = 'PUBLIC') = (published_at IS NOT NULL));

-- A trusted extension in the standard distribution; name search across all users needs it.
CREATE EXTENSION IF NOT EXISTS pg_trgm;

-- Both indexes cover public rows only: the Explore order with its keyset cursor, and name search.
CREATE INDEX recipe_public_published_idx ON recipe (published_at DESC, id DESC)
    WHERE visibility = 'PUBLIC';
CREATE INDEX recipe_public_name_trgm_idx ON recipe USING gin (lower(name) gin_trgm_ops)
    WHERE visibility = 'PUBLIC';

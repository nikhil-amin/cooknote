-- Feature 004: indexes for My Recipes (specs/004-recipe-management/data-model.md, research R4).
--
-- One index per sort order. Each leads with owner_id, so each also serves ownership lookups and
-- the cascade from user_account that recipe_owner_idx served. No trigram index: name search runs
-- within one owner's rows.

DROP INDEX recipe_owner_idx;
CREATE INDEX recipe_owner_updated_idx ON recipe (owner_id, updated_at DESC, id DESC);
CREATE INDEX recipe_owner_created_idx ON recipe (owner_id, created_at, id);
CREATE INDEX recipe_owner_name_idx    ON recipe (owner_id, lower(name), created_at, id);

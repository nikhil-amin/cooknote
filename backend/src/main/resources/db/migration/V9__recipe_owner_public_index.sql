-- Feature 007: public user profiles (specs/007-public-profiles/data-model.md "Migration V9",
-- research R6).
--
-- One user's public recipes, newest published first: the profile list, its keyset cursor and the
-- published-recipe count. Public rows only.

CREATE INDEX recipe_owner_public_published_idx ON recipe (owner_id, published_at DESC, id DESC)
    WHERE visibility = 'PUBLIC';

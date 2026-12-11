-- Feature 006: saved recipes (specs/006-saved-recipes/data-model.md "Migration V8", research R2).
--
-- A bookmark is only a reference: no recipe field is copied. The primary key allows one bookmark
-- per user and recipe; the cascades remove bookmarks with the recipe or with either account.

CREATE TABLE bookmark (
    user_id    uuid        NOT NULL,
    recipe_id  uuid        NOT NULL,
    created_at timestamptz NOT NULL,
    CONSTRAINT bookmark_pkey PRIMARY KEY (user_id, recipe_id),
    CONSTRAINT bookmark_user_fk FOREIGN KEY (user_id) REFERENCES user_account (id) ON DELETE CASCADE,
    CONSTRAINT bookmark_recipe_fk FOREIGN KEY (recipe_id) REFERENCES recipe (id) ON DELETE CASCADE
);

-- The Saved order with its keyset cursor, and removal of a recipe's bookmarks.
CREATE INDEX bookmark_user_saved_idx ON bookmark (user_id, created_at DESC, recipe_id DESC);
CREATE INDEX bookmark_recipe_idx ON bookmark (recipe_id);

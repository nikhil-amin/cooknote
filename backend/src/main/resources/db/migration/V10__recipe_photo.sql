-- Feature 008: recipe photos (specs/008-recipe-photos/data-model.md "Migration V10", research R7).
--
-- At most one photo per recipe: the recipe is the primary key, and the row goes with the recipe
-- (and, through recipe.owner_id, with the account) by cascade. The photo ID names the files and
-- the image addresses, and is new for every upload. Width and height are the display version's.
-- The original file name, bytes, type and metadata are never stored.

CREATE TABLE recipe_photo (
    recipe_id  uuid        NOT NULL,
    id         uuid        NOT NULL,
    width      integer     NOT NULL,
    height     integer     NOT NULL,
    created_at timestamptz NOT NULL,
    CONSTRAINT recipe_photo_pkey PRIMARY KEY (recipe_id),
    CONSTRAINT recipe_photo_recipe_fk FOREIGN KEY (recipe_id) REFERENCES recipe (id) ON DELETE CASCADE,
    CONSTRAINT recipe_photo_id_uq UNIQUE (id),
    CONSTRAINT recipe_photo_width_ck CHECK (width BETWEEN 1 AND 1600),
    CONSTRAINT recipe_photo_height_ck CHECK (height BETWEEN 1 AND 1600)
);

-- Feature 003: saved recipes (specs/003-ai-recipe-creation/data-model.md, entities recipe,
-- recipe_ingredient and recipe_step; requirements §5).
--
-- A recipe is created only by the owner's explicit save (FR-023) and is private by
-- construction: nothing can publish yet, so there is no visibility column (data-model.md).
-- Total time is never stored (BR-09). Counts of ingredients and steps are checked by the
-- application (RecipeContentRules).

CREATE TABLE recipe (
    id                   uuid          NOT NULL,
    owner_id             uuid          NOT NULL,
    source_submission_id uuid          NOT NULL,
    name                 varchar(200)  NOT NULL,
    classification       varchar(10)   NOT NULL,
    prep_minutes         integer,
    cook_minutes         integer,
    servings             varchar(100),
    created_at           timestamptz   NOT NULL,
    updated_at           timestamptz   NOT NULL,
    version              bigint        NOT NULL DEFAULT 0,
    CONSTRAINT recipe_pkey PRIMARY KEY (id),
    CONSTRAINT recipe_owner_fk FOREIGN KEY (owner_id) REFERENCES user_account (id) ON DELETE CASCADE,
    -- NO ACTION is checked at the end of the statement, after both cascades from user_account.
    CONSTRAINT recipe_source_submission_fk FOREIGN KEY (source_submission_id) REFERENCES submission (id),
    -- One recipe per submission (SC-004).
    CONSTRAINT recipe_source_submission_uq UNIQUE (source_submission_id),
    CONSTRAINT recipe_name_ck CHECK (btrim(name) <> ''),
    CONSTRAINT recipe_classification_ck CHECK (classification IN ('VEG', 'NON_VEG')),
    CONSTRAINT recipe_prep_minutes_ck CHECK (prep_minutes BETWEEN 0 AND 10080),
    CONSTRAINT recipe_cook_minutes_ck CHECK (cook_minutes BETWEEN 0 AND 10080)
);

CREATE INDEX recipe_owner_idx ON recipe (owner_id);

CREATE TABLE recipe_ingredient (
    recipe_id uuid          NOT NULL,
    position  integer       NOT NULL,
    name      varchar(200)  NOT NULL,
    quantity  varchar(100),
    unit      varchar(100),
    CONSTRAINT recipe_ingredient_pkey PRIMARY KEY (recipe_id, position),
    CONSTRAINT recipe_ingredient_recipe_fk FOREIGN KEY (recipe_id) REFERENCES recipe (id) ON DELETE CASCADE,
    CONSTRAINT recipe_ingredient_name_ck CHECK (btrim(name) <> '')
);

CREATE TABLE recipe_step (
    recipe_id uuid           NOT NULL,
    position  integer        NOT NULL,
    text      varchar(2000)  NOT NULL,
    CONSTRAINT recipe_step_pkey PRIMARY KEY (recipe_id, position),
    CONSTRAINT recipe_step_recipe_fk FOREIGN KEY (recipe_id) REFERENCES recipe (id) ON DELETE CASCADE,
    CONSTRAINT recipe_step_text_ck CHECK (btrim(text) <> '')
);

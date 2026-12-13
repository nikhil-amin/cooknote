-- Feature 010: guided recipe creation (specs/010-guided-recipe-creation/data-model.md
-- "Migration V12 outline", research R1-R5, R10).
--
-- An entry now holds three texts (title, ingredients, method) and a photo, and a successful
-- analysis saves the recipe by itself, so the reviewable draft and ANALYSIS_READY are gone.

-- The old trigger names original_text, so it goes before anything updates a row.
DROP TRIGGER submission_immutable_columns ON submission;
DROP FUNCTION submission_immutable_columns();

ALTER TABLE submission RENAME COLUMN original_text TO method_text;
ALTER TABLE submission RENAME CONSTRAINT submission_text_length_ck TO submission_method_length_ck;

-- title and ingredients_text are null only on rows created before this migration.
ALTER TABLE submission
    ADD COLUMN title             varchar(200),
    ADD COLUMN ingredients_text  text,
    ADD COLUMN version           integer NOT NULL DEFAULT 0,
    ADD COLUMN planned_recipe_id uuid;

-- The ID the recipe has, or will have. It is also the photo folder (research R4).
UPDATE submission s
   SET planned_recipe_id = r.id
  FROM recipe r
 WHERE r.source_submission_id = s.id;
UPDATE submission SET planned_recipe_id = gen_random_uuid() WHERE planned_recipe_id IS NULL;

ALTER TABLE submission
    ALTER COLUMN planned_recipe_id SET NOT NULL,
    ADD CONSTRAINT submission_planned_recipe_uq UNIQUE (planned_recipe_id),
    ADD CONSTRAINT submission_title_ingredients_ck CHECK ((title IS NULL) = (ingredients_text IS NULL)),
    ADD CONSTRAINT submission_title_length_ck CHECK (title IS NULL OR char_length(title) BETWEEN 1 AND 200),
    ADD CONSTRAINT submission_ingredients_length_ck
        CHECK (ingredients_text IS NULL OR char_length(ingredients_text) BETWEEN 1 AND 5000);

-- Drafts waiting for review become private recipes (research R10). They were validated when they
-- were stored; only the zero-ingredient case cannot be a recipe. Values are trimmed, and empty
-- optional values stored as null, as a save did.
INSERT INTO recipe (id, owner_id, source_submission_id, name, classification, prep_minutes, cook_minutes,
                    servings, created_at, updated_at, visibility)
SELECT s.planned_recipe_id,
       s.owner_id,
       s.id,
       btrim(s.draft ->> 'name', E' \t\r\n'),
       btrim(s.draft ->> 'classification', E' \t\r\n'),
       (s.draft ->> 'prepMinutes')::integer,
       (s.draft ->> 'cookMinutes')::integer,
       nullif(btrim(s.draft ->> 'servings', E' \t\r\n'), ''),
       now(),
       now(),
       'PRIVATE'
  FROM submission s
 WHERE s.status = 'ANALYSIS_READY'
   AND jsonb_array_length(s.draft -> 'ingredients') > 0;

INSERT INTO recipe_ingredient (recipe_id, position, name, quantity, unit)
SELECT s.planned_recipe_id,
       i.ordinality - 1,
       btrim(i.value ->> 'name', E' \t\r\n'),
       nullif(btrim(i.value ->> 'quantity', E' \t\r\n'), ''),
       nullif(btrim(i.value ->> 'unit', E' \t\r\n'), '')
  FROM submission s
 CROSS JOIN LATERAL jsonb_array_elements(s.draft -> 'ingredients') WITH ORDINALITY AS i(value, ordinality)
 WHERE s.status = 'ANALYSIS_READY';

INSERT INTO recipe_step (recipe_id, position, text)
SELECT s.planned_recipe_id,
       t.ordinality - 1,
       btrim(t.value, E' \t\r\n')
  FROM submission s
 CROSS JOIN LATERAL jsonb_array_elements_text(s.draft -> 'steps') WITH ORDINALITY AS t(value, ordinality)
 WHERE s.status = 'ANALYSIS_READY'
   AND jsonb_array_length(s.draft -> 'ingredients') > 0;

UPDATE submission
   SET status = 'SAVED', status_changed_at = now()
 WHERE status = 'ANALYSIS_READY'
   AND jsonb_array_length(draft -> 'ingredients') > 0;

UPDATE submission
   SET status = 'FAILED', status_changed_at = now(), last_failed_at = now(),
       last_failure_category = 'RULE_VIOLATION'
 WHERE status = 'ANALYSIS_READY';

ALTER TABLE submission
    DROP CONSTRAINT submission_draft_ck,
    DROP COLUMN draft,
    DROP CONSTRAINT submission_status_ck,
    ADD CONSTRAINT submission_status_ck
        CHECK (status IN ('PENDING_ANALYSIS', 'PROCESSING', 'FAILED', 'SAVED'));

-- The owner and the reserved recipe ID never change. The texts change only while the entry is
-- waiting or failed, whatever a future statement tries (BR-07 as amended, research R1).
CREATE FUNCTION submission_guard_columns() RETURNS trigger
    LANGUAGE plpgsql AS
$$
BEGIN
    IF NEW.owner_id IS DISTINCT FROM OLD.owner_id THEN
        RAISE EXCEPTION 'submission.owner_id is immutable' USING ERRCODE = 'integrity_constraint_violation';
    END IF;
    IF NEW.planned_recipe_id IS DISTINCT FROM OLD.planned_recipe_id THEN
        RAISE EXCEPTION 'submission.planned_recipe_id is immutable'
            USING ERRCODE = 'integrity_constraint_violation';
    END IF;
    IF OLD.status NOT IN ('PENDING_ANALYSIS', 'FAILED')
        AND (NEW.title IS DISTINCT FROM OLD.title
            OR NEW.ingredients_text IS DISTINCT FROM OLD.ingredients_text
            OR NEW.method_text IS DISTINCT FROM OLD.method_text) THEN
        RAISE EXCEPTION 'submission texts cannot change while %', OLD.status
            USING ERRCODE = 'integrity_constraint_violation';
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER submission_guard_columns
    BEFORE UPDATE ON submission
    FOR EACH ROW
EXECUTE FUNCTION submission_guard_columns();

-- The photo of an unfinished entry. On success the row moves to recipe_photo with the same ID, and
-- the files, already in the recipe's folder, stay where they are (research R4, R5).
CREATE TABLE submission_photo (
    submission_id uuid        NOT NULL,
    id            uuid        NOT NULL,
    width         integer     NOT NULL,
    height        integer     NOT NULL,
    created_at    timestamptz NOT NULL,
    CONSTRAINT submission_photo_pkey PRIMARY KEY (submission_id),
    CONSTRAINT submission_photo_submission_fk FOREIGN KEY (submission_id) REFERENCES submission (id) ON DELETE CASCADE,
    CONSTRAINT submission_photo_id_uq UNIQUE (id),
    CONSTRAINT submission_photo_width_ck CHECK (width BETWEEN 1 AND 1600),
    CONSTRAINT submission_photo_height_ck CHECK (height BETWEEN 1 AND 1600)
);

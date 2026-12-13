import type { Classification } from '../../features/submissions/submissionsApi';
import { FoodSymbol } from '../FoodMark';
import { FieldErrorText, TextField } from '../forms/TextField';
import { IngredientListEditor } from './IngredientListEditor';
import { MINUTES_HINT, type RecipeFormValues } from './recipeForm';
import { StepListEditor } from './StepListEditor';
import './recipeEditor.css';

export interface RecipeContentFieldsProps {
  values: RecipeFormValues;
  /** The values that changed. */
  onChange: (change: Partial<RecipeFormValues>) => void;
  /** Field errors by field id. */
  errors: Partial<Record<string, string>>;
  /** The message of the polite live region (rows added, moved or removed). */
  announcement: string;
  onAnnounce: (message: string) => void;
}

const CLASSIFICATION_OPTIONS: { value: Classification; label: string }[] = [
  { value: 'VEG', label: 'Veg' },
  { value: 'NON_VEG', label: 'Non-veg' },
];

/** Every editable field of a recipe, shared by the draft review and Edit recipe (004 FR-010). */
export function RecipeContentFields({
  values,
  onChange,
  errors,
  announcement,
  onAnnounce,
}: RecipeContentFieldsProps) {
  return (
    <>
      <TextField
        id="name"
        label="Recipe name"
        value={values.name}
        onChange={(name) => {
          onChange({ name });
        }}
        error={errors.name}
      />
      <fieldset
        className="field-group"
        aria-describedby={errors.classification !== undefined ? 'classification-error' : undefined}
      >
        <legend>Classification</legend>
        <div className="radio-tiles">
          {errors.classification !== undefined && (
            <FieldErrorText id="classification-error" message={errors.classification} />
          )}
          {CLASSIFICATION_OPTIONS.map((option, index) => (
            <label key={option.value} className="radio-option radio-tile">
              <input
                id={index === 0 ? 'classification' : undefined}
                type="radio"
                name="classification"
                value={option.value}
                checked={values.classification === option.value}
                onChange={() => {
                  onChange({ classification: option.value });
                }}
              />
              <FoodSymbol classification={option.value} />
              {option.label}
            </label>
          ))}
        </div>
      </fieldset>
      <IngredientListEditor
        rows={values.ingredients}
        onChange={(ingredients) => {
          onChange({ ingredients });
        }}
        errors={errors}
        onAnnounce={onAnnounce}
      />
      <StepListEditor
        rows={values.steps}
        onChange={(steps) => {
          onChange({ steps });
        }}
        errors={errors}
        onAnnounce={onAnnounce}
      />
      <div className="minutes-fields">
        <TextField
          id="prepMinutes"
          label="Preparation minutes"
          hint={MINUTES_HINT}
          value={values.prepMinutes}
          onChange={(prepMinutes) => {
            onChange({ prepMinutes });
          }}
          error={errors.prepMinutes}
        />
        <TextField
          id="cookMinutes"
          label="Cooking minutes"
          hint={MINUTES_HINT}
          value={values.cookMinutes}
          onChange={(cookMinutes) => {
            onChange({ cookMinutes });
          }}
          error={errors.cookMinutes}
        />
      </div>
      <TextField
        id="servings"
        label="Servings"
        value={values.servings}
        onChange={(servings) => {
          onChange({ servings });
        }}
        error={errors.servings}
      />
      <p className="visually-hidden" role="status">
        {announcement}
      </p>
    </>
  );
}

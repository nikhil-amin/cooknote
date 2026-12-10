import type { RecipeContent, Classification } from '../../features/submissions/submissionsApi';
import { type IngredientRow, ingredientRow } from './IngredientListEditor';
import { type TextRow, textRow } from './StepListEditor';

export const MINUTES_INVALID = 'Enter a whole number of minutes, or leave it empty.';
export const MINUTES_HINT = 'Empty means Not specified.';

/** A recipe as the form holds it: every input as text, list rows with stable keys. */
export interface RecipeFormValues {
  name: string;
  classification: Classification;
  ingredients: IngredientRow[];
  steps: TextRow[];
  prepMinutes: string;
  cookMinutes: string;
  servings: string;
}

export type FormContent =
  | { ok: true; content: RecipeContent }
  | { ok: false; fieldErrors: Partial<Record<string, string>> };

/** Empty → null; a whole number → that number; anything else → invalid. */
export function parseMinutes(value: string): number | null | 'invalid' {
  const trimmed = value.trim();
  if (trimmed === '') {
    return null;
  }
  return /^\d+$/.test(trimmed) ? Number(trimmed) : 'invalid';
}

export function emptyToNull(value: string): string | null {
  return value.trim() === '' ? null : value;
}

/** The form's starting values for a draft or a saved recipe. */
export function toFormValues(content: RecipeContent): RecipeFormValues {
  return {
    name: content.name,
    classification: content.classification,
    ingredients: content.ingredients.map((item) =>
      ingredientRow(item.name, item.quantity ?? '', item.unit ?? ''),
    ),
    steps: content.steps.map((step) => textRow('step', step)),
    prepMinutes: content.prepMinutes?.toString() ?? '',
    cookMinutes: content.cookMinutes?.toString() ?? '',
    servings: content.servings ?? '',
  };
}

/** What to send, or the minute fields that cannot be sent as numbers. */
export function toRecipeContent(values: RecipeFormValues): FormContent {
  const prep = parseMinutes(values.prepMinutes);
  const cook = parseMinutes(values.cookMinutes);
  if (prep === 'invalid' || cook === 'invalid') {
    const fieldErrors: Partial<Record<string, string>> = {};
    if (prep === 'invalid') {
      fieldErrors.prepMinutes = MINUTES_INVALID;
    }
    if (cook === 'invalid') {
      fieldErrors.cookMinutes = MINUTES_INVALID;
    }
    return { ok: false, fieldErrors };
  }
  return {
    ok: true,
    content: {
      name: values.name,
      classification: values.classification,
      ingredients: values.ingredients.map((row) => ({
        name: row.name,
        quantity: emptyToNull(row.quantity),
        unit: emptyToNull(row.unit),
      })),
      steps: values.steps.map((row) => row.text),
      prepMinutes: prep,
      cookMinutes: cook,
      servings: emptyToNull(values.servings),
    },
  };
}

/** Field ids in the order they appear on screen, for the error summary. */
export function fieldOrder(values: RecipeFormValues): string[] {
  return [
    'name',
    'classification',
    'ingredients',
    ...values.ingredients.flatMap((_, index) =>
      ['name', 'quantity', 'unit'].map((field) => `ingredients-${String(index)}-${field}`),
    ),
    'steps',
    ...values.steps.map((_, index) => `steps-${String(index)}`),
    'prepMinutes',
    'cookMinutes',
    'servings',
  ];
}

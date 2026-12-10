import { describe, expect, it } from 'vitest';
import {
  emptyToNull,
  fieldOrder,
  MINUTES_INVALID,
  parseMinutes,
  toFormValues,
  toRecipeContent,
} from './recipeForm';

const CONTENT = {
  name: 'Dal',
  classification: 'VEG' as const,
  ingredients: [
    { name: 'dal', quantity: '1', unit: 'cup' },
    { name: 'salt', quantity: null, unit: null },
  ],
  steps: ['Wash.', 'Boil.'],
  prepMinutes: null,
  cookMinutes: 0,
  servings: null,
};

describe('recipeForm', () => {
  it.each([
    ['', null],
    ['   ', null],
    ['0', 0],
    [' 45 ', 45],
    ['1.5', 'invalid'],
    ['-1', 'invalid'],
    ['ten', 'invalid'],
  ])('parses minutes %j as %j', (text, value) => {
    expect(parseMinutes(text)).toBe(value);
  });

  it('turns blank text into null', () => {
    expect(emptyToNull('  ')).toBeNull();
    expect(emptyToNull('two')).toBe('two');
  });

  it('round-trips recipe content through the form', () => {
    expect(toRecipeContent(toFormValues(CONTENT))).toEqual({ ok: true, content: CONTENT });
  });

  it('reports both minute fields when they are not whole numbers', () => {
    const values = { ...toFormValues(CONTENT), prepMinutes: 'a', cookMinutes: '2.5' };

    expect(toRecipeContent(values)).toEqual({
      ok: false,
      fieldErrors: { prepMinutes: MINUTES_INVALID, cookMinutes: MINUTES_INVALID },
    });
  });

  it('orders the error summary like the screen', () => {
    expect(fieldOrder(toFormValues(CONTENT))).toEqual([
      'name',
      'classification',
      'ingredients',
      'ingredients-0-name',
      'ingredients-0-quantity',
      'ingredients-0-unit',
      'ingredients-1-name',
      'ingredients-1-quantity',
      'ingredients-1-unit',
      'steps',
      'steps-0',
      'steps-1',
      'prepMinutes',
      'cookMinutes',
      'servings',
    ]);
  });
});

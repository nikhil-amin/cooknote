import { expect, test } from '@playwright/test';
import {
  FR_AI_01_EXAMPLE,
  navLink,
  registerViaUi,
  uniqueUsername,
  waitForStatusText,
} from './helpers';

// Journey §7.1 (spec US1): describe a recipe, review the draft and save it (SC-001, SC-002).
test('describe a recipe, review the draft and save it', async ({ page }) => {
  const start = Date.now();
  await registerViaUi(page, uniqueUsername('Cook'));

  await navLink(page, 'Add Recipe').click();
  await expect(page.getByRole('heading', { level: 1, name: 'Add a recipe' })).toBeVisible();
  await page.getByLabel('Recipe description').fill(FR_AI_01_EXAMPLE);
  const analyseClicked = Date.now();
  await page.getByRole('button', { name: 'Analyse Recipe' }).click();
  await expect(page).toHaveURL(/\/submissions\/[0-9a-f-]{36}$/);
  const submissionUrl = page.url();

  // SC-002: the draft is ready within 10 s of Analyse Recipe.
  const review = page.getByRole('link', { name: 'Review draft' });
  await expect(review).toBeVisible({ timeout: 10_000 });
  expect(Date.now() - analyseClicked).toBeLessThan(10_000);
  await waitForStatusText(page, 'Your recipe draft is ready.');

  await review.click();
  await expect(page.getByRole('heading', { level: 1, name: 'Review your recipe' })).toBeVisible();
  const onions = page.getByRole('group', { name: 'Ingredient 1' });
  await expect(onions.getByLabel('Name')).toHaveValue('onions');
  await expect(onions.getByLabel('Quantity')).toHaveValue('two');
  const tomatoes = page.getByRole('group', { name: 'Ingredient 2' });
  await expect(tomatoes.getByLabel('Name')).toHaveValue('tomatoes');
  await expect(tomatoes.getByLabel('Quantity')).toHaveValue('three');
  await expect(page.getByRole('group', { name: 'Ingredient 9' }).getByLabel('Name')).toHaveValue(
    'paneer',
  );
  await expect(page.getByRole('radio', { name: 'Veg', exact: true })).toBeChecked();
  await expect(page.getByLabel('Cooking minutes')).toHaveValue('');

  await page.getByLabel('Recipe name').fill('Paneer tomato curry');
  await page.getByRole('button', { name: 'Save Recipe' }).click();

  await expect(page).toHaveURL(submissionUrl);
  await waitForStatusText(page, 'Recipe saved. Only you can see it.');

  // The confirmation links to the saved recipe, which My Recipes lists.
  await page.getByRole('link', { name: 'View recipe' }).click();
  await expect(page.getByRole('heading', { level: 1, name: 'Paneer tomato curry' })).toBeVisible();
  await page.getByRole('link', { name: 'Back to My Recipes' }).click();
  await expect(page.getByRole('link', { name: 'Paneer tomato curry' })).toBeVisible();

  // A saved submission is no longer pending.
  await page.getByRole('link', { name: 'Pending AI submissions' }).click();
  await expect(page.getByText('No recipes waiting. Add a recipe to get started.')).toBeVisible();

  // SC-001: the whole journey takes under 2 minutes.
  expect(Date.now() - start).toBeLessThan(120_000);
});

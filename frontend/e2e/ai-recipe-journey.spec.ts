import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { expect, test } from '@playwright/test';
import {
  FR_AI_01_INGREDIENTS,
  FR_AI_01_EXAMPLE,
  navLink,
  registerViaUi,
  uniqueUsername,
} from './helpers';

// Journey §7.1 (010 US1, US2): write a recipe, find it saved and private, then publish it from its
// card (SC-001, SC-002).
test('add a recipe in your own words and find it saved in My Recipes', async ({ page }) => {
  const start = Date.now();
  await registerViaUi(page, uniqueUsername('Cook'));

  await navLink(page, 'Add Recipe').click();
  await expect(page.getByRole('heading', { level: 1, name: 'Add a recipe' })).toBeVisible();
  await page.getByLabel('Title').fill('Paneer tomato curry');
  await page.getByLabel('Ingredients').fill(FR_AI_01_INGREDIENTS);
  await page.getByLabel('Method').fill(FR_AI_01_EXAMPLE);
  await page
    .locator('input[type="file"]')
    .setInputFiles(path.join(path.dirname(fileURLToPath(import.meta.url)), 'fixtures', 'dish.jpg'));
  const added = Date.now();
  await page.getByRole('button', { name: 'Add recipe' }).click();

  await expect(
    page.getByText('Recipe added. It will appear in My Recipes, private', { exact: false }),
  ).toBeVisible();

  // SC-002: the recipe is there within 10 s of Add recipe, with nothing to review.
  const recipe = page.getByRole('link', { name: 'Paneer tomato curry', exact: true });
  await expect(recipe).toBeVisible({ timeout: 10_000 });
  expect(Date.now() - added).toBeLessThan(10_000);
  await expect(page.getByRole('heading', { name: /^In review/ })).toHaveCount(0);

  // SC-004: nothing is published by the analysis itself.
  await page.goto('/explore?q=Paneer%20tomato%20curry');
  await expect(page.getByRole('heading', { level: 1, name: 'Explore' })).toBeVisible();
  await expect(page.getByRole('link', { name: 'Paneer tomato curry' })).toHaveCount(0);
  await page.goto('/');

  // Publishing happens from the card; making it private asks first.
  const visibility = page.getByRole('button', { name: /^(Public|Private): Paneer tomato curry$/ });
  await expect(visibility).toHaveText('Private');
  await visibility.click();
  await expect(visibility).toHaveText('Public');
  await visibility.click();
  const dialog = page.getByRole('dialog', { name: 'Make this recipe private?' });
  await dialog.getByRole('button', { name: 'Make private' }).click();
  await expect(visibility).toHaveText('Private');

  await recipe.click();
  await expect(page.getByRole('heading', { level: 1, name: 'Paneer tomato curry' })).toBeVisible();
  const ingredients = page.getByRole('list', { name: 'Ingredients' }).getByRole('listitem');
  await expect(ingredients.nth(0)).toHaveText('two onions');
  await expect(ingredients.nth(1)).toHaveText('three tomatoes');
  await expect(ingredients.nth(8)).toHaveText('paneer');
  await expect(page.getByRole('list', { name: 'Steps' }).getByRole('listitem')).toHaveCount(6);
  await expect(page.getByRole('img', { name: 'Photo of Paneer tomato curry' })).toBeVisible();

  // SC-001: the whole journey takes under 2 minutes.
  expect(Date.now() - start).toBeLessThan(120_000);
});

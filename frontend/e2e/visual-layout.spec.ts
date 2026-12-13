import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { expect, type Locator, type Page, test } from '@playwright/test';
import {
  createRecipe,
  openMyRecipeViaUi,
  recipeText,
  registerViaUi,
  uniqueUsername,
} from './helpers';

// Feature 011: the redesign's layout promises that tests can measure (spec SC-001, SC-002).
const PHONE = { width: 375, height: 667 };
const fixtures = path.join(path.dirname(fileURLToPath(import.meta.url)), 'fixtures');

test.use({ viewport: PHONE });

/** True when the whole box of `locator` is inside the viewport. */
async function fullyInView(page: Page, locator: Locator): Promise<boolean> {
  const box = await locator.boundingBox();
  const size = page.viewportSize();
  if (box === null || size === null) {
    return false;
  }
  return (
    box.x >= 0 && box.y >= 0 && box.x + box.width <= size.width && box.y + box.height <= size.height
  );
}

test('recipe details photo is framed', async ({ page }) => {
  test.setTimeout(60_000);
  await registerViaUi(page, uniqueUsername('Framed'));
  const name = 'Tall plate of paneer';
  await createRecipe(page, recipeText(name, { photo: path.join(fixtures, 'dish-tall.jpg') }));

  await openMyRecipeViaUi(page, name);
  await page.evaluate(() => {
    window.scrollTo(0, 0);
  });
  const photo = page.getByRole('img', { name: `Photo of ${name}` });
  await expect(photo).toBeVisible();
  await expect
    .poll(async () => (await photo.boundingBox())?.height ?? Number.POSITIVE_INFINITY)
    .toBeLessThanOrEqual(PHONE.height * 0.5);
  expect(await fullyInView(page, page.getByRole('heading', { level: 1, name }))).toBe(true);
});

test('add recipe first viewport', async ({ page }) => {
  await registerViaUi(page, uniqueUsername('FirstView'));
  await page.goto('/recipes/new');

  const title = page.getByLabel('Title');
  await expect(title).toBeVisible();
  expect(await fullyInView(page, title)).toBe(true);
  expect(await fullyInView(page, page.locator('label', { hasText: /^Ingredients$/ }))).toBe(true);

  const height = (await title.boundingBox())?.height ?? 0;
  expect(height).toBeGreaterThanOrEqual(44);
  expect(height).toBeLessThanOrEqual(52);
});

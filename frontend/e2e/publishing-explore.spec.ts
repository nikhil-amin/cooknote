import { expect, test } from '@playwright/test';
import {
  navLink,
  openAnonymousPage,
  openMyRecipeViaUi,
  publishRecipeViaUi,
  registerViaUi,
  saveRecipeViaUi,
  uniqueUsername,
} from './helpers';

// Critical journey 2 (005 SC-001, SC-002, SC-007): publish, share, discover, withdraw.
test('publish a recipe, share it, find it in Explore, and make it private again', async ({
  page,
  context,
  browser,
}) => {
  test.setTimeout(90_000);
  await context.grantPermissions(['clipboard-read', 'clipboard-write']);
  const username = uniqueUsername('Share');
  const name = `Shared paneer ${username}`;
  await registerViaUi(page, username);
  await saveRecipeViaUi(page, name, 'Veg');
  const recipeUrl = await openMyRecipeViaUi(page, name);

  // SC-001: from the details screen to a copied link in under 10 s.
  const start = Date.now();
  await publishRecipeViaUi(page);
  await page.getByRole('button', { name: 'Copy link' }).click();
  await expect(page.getByText('Link copied.')).toBeVisible();
  expect(Date.now() - start).toBeLessThan(10_000);
  const link = await page.evaluate(() => navigator.clipboard.readText());
  expect(link).toBe(recipeUrl);

  // SC-002: someone with no account opens the link and sees the whole recipe.
  const visitor = await openAnonymousPage(browser);
  await visitor.goto(link);
  await expect(visitor.getByRole('heading', { level: 1, name })).toBeVisible();
  await expect(visitor.locator('.recipe-creator')).toHaveText(`by ${username}`);
  await expect(visitor.getByRole('heading', { name: 'Ingredients' })).toBeVisible();
  await expect(visitor.getByRole('main')).toContainText('paneer');
  await expect(visitor.getByRole('link', { name: 'Edit' })).toHaveCount(0);
  await expect(visitor.getByRole('button', { name: 'Delete', exact: true })).toHaveCount(0);
  await expect(visitor.getByRole('button', { name: 'Make private' })).toHaveCount(0);

  // The visitor finds it in Explore by name and type.
  await visitor.getByRole('link', { name: 'Back to Explore' }).click();
  await visitor.getByLabel('Search recipes').fill(name.toUpperCase());
  const card = visitor.getByRole('link', { name });
  await expect(visitor.getByTestId('explore-announcement')).toHaveText('1 recipe shown');
  // click, not check: the radio follows the URL, which React Router updates in a transition.
  const nonVeg = visitor.getByRole('radio', { name: 'Non-veg' });
  await nonVeg.click();
  await expect(nonVeg).toBeChecked();
  await expect(visitor.getByText('No recipes match your search.')).toBeVisible();
  const veg = visitor.getByRole('radio', { name: 'Veg', exact: true });
  await veg.click();
  await expect(veg).toBeChecked();
  await expect(card).toBeVisible();
  await card.click();
  await expect(visitor.getByRole('heading', { level: 1, name })).toBeVisible();
  await visitor.getByRole('link', { name: 'Back to Explore' }).click();
  await expect(visitor).toHaveURL(/\/explore\?.*type=/i);
  await expect(card).toBeVisible();

  // The owner withdraws it, after the confirmation.
  await page.getByRole('button', { name: 'Make private' }).click();
  const dialog = page.getByRole('dialog', { name: 'Make this recipe private?' });
  await expect(dialog).toContainText(
    'Making this recipe private will remove it from the Saved collections of everyone who ' +
      'bookmarked it.',
  );
  await dialog.getByRole('button', { name: 'Make private' }).click();
  await expect(page.getByText('This recipe is now private.')).toBeVisible();

  // SC-007: the link stops working and Explore leaves the recipe out.
  await visitor.goto(link);
  await expect(
    visitor.getByRole('heading', { level: 1, name: 'Recipe not available' }),
  ).toBeVisible();
  await visitor.getByRole('link', { name: 'Back to Explore' }).click();
  await visitor.getByLabel('Search recipes').fill(name);
  await expect(visitor.getByText('No recipes match your search.')).toBeVisible();

  // Signed out, the home address shows Explore; signed in, it stays My Recipes.
  await visitor.goto('/');
  await expect(visitor).toHaveURL(/\/explore$/);
  await expect(visitor.getByRole('heading', { level: 1, name: 'Explore' })).toBeVisible();
  await navLink(page, 'Explore').click();
  await expect(page.getByRole('heading', { level: 1, name: 'Explore' })).toBeVisible();
  await navLink(page, 'My Recipes').click();
  await expect(page.getByRole('link', { name })).toBeVisible();

  // 010 SC-005: publish and withdraw from the My Recipes card, without opening the recipe.
  await page.getByRole('button', { name: `Private: ${name}` }).click();
  await expect(page.getByRole('button', { name: `Public: ${name}` })).toBeVisible();
  await visitor.goto(link);
  await expect(visitor.getByRole('heading', { level: 1, name })).toBeVisible();
  await page.getByRole('button', { name: `Public: ${name}` }).click();
  await dialog.getByRole('button', { name: 'Make private' }).click();
  await expect(page.getByRole('button', { name: `Private: ${name}` })).toBeVisible();
  await visitor.reload();
  await expect(
    visitor.getByRole('heading', { level: 1, name: 'Recipe not available' }),
  ).toBeVisible();
  await visitor.context().close();
});

import { expect, test } from '@playwright/test';
import {
  bookmarkRecipeViaUi,
  navLink,
  openAnonymousPage,
  openMyRecipeViaUi,
  PASSWORD,
  publishRecipeViaUi,
  registerViaUi,
  saveRecipeViaUi,
  uniqueUsername,
} from './helpers';

// Critical journeys 3–6 (006 SC-001, SC-006): save, follow the original, and lose what goes away.
test('save a public recipe, see its changes, and lose it when made private or deleted', async ({
  page,
  browser,
}) => {
  test.setTimeout(150_000);
  const cook = uniqueUsername('Cook');
  const fan = uniqueUsername('Fan');
  const first = `Saved paneer ${cook}`;
  const renamed = `Renamed paneer ${cook}`;
  const second = `Saved soup ${cook}`;

  // A shares two recipes.
  await registerViaUi(page, cook);
  await saveRecipeViaUi(page, first, 'Veg');
  await saveRecipeViaUi(page, second, 'Veg');
  const firstUrl = await openMyRecipeViaUi(page, first);
  await publishRecipeViaUi(page);
  const secondUrl = await openMyRecipeViaUi(page, second);
  await publishRecipeViaUi(page);
  // The owner is not offered Save.
  await expect(page.getByRole('button', { name: `Save ${second}` })).toHaveCount(0);

  const saver = await openAnonymousPage(browser);
  await registerViaUi(saver, fan);

  // A visitor is asked to log in, comes back to the recipe, and nothing was saved for them.
  const visitor = await openAnonymousPage(browser);
  await visitor.goto(firstUrl);
  await visitor.getByRole('link', { name: 'Log in to save' }).click();
  await visitor.getByLabel('Username').fill(fan);
  await visitor.getByLabel('Password', { exact: true }).fill(PASSWORD);
  await visitor.getByRole('button', { name: 'Log in' }).click();
  await expect(visitor).toHaveURL(firstUrl);
  await expect(visitor.getByRole('button', { name: `Save ${first}` })).toBeVisible();
  await visitor.context().close();

  // SC-001: from another user's recipe to seeing it in Saved in under 5 s.
  await saver.goto(firstUrl);
  await expect(saver.getByRole('button', { name: `Save ${first}` })).toBeVisible();
  const start = Date.now();
  await bookmarkRecipeViaUi(saver);
  await navLink(saver, 'Saved').click();
  await expect(saver.getByRole('link', { name: first })).toBeVisible();
  expect(Date.now() - start).toBeLessThan(5_000);
  await expect(saver.getByRole('listitem').filter({ hasText: first })).toContainText(`by ${cook}`);

  // Journey 4: the owner's edit shows in Saved.
  await page.goto(`${firstUrl}/edit`);
  await page.getByLabel('Recipe name').fill(renamed);
  await page.getByRole('button', { name: 'Save changes' }).click();
  await expect(page.getByText('Changes saved.')).toBeVisible();
  await saver.reload();
  await expect(saver.getByRole('link', { name: renamed })).toBeVisible();
  await expect(saver.getByRole('link', { name: first })).toHaveCount(0);

  // Journey 5: made private while the saver still has the list open.
  await page.goto(firstUrl);
  await page.getByRole('button', { name: 'Make private' }).click();
  await page
    .getByRole('dialog', { name: 'Make this recipe private?' })
    .getByRole('button', { name: 'Make private' })
    .click();
  await expect(page.getByText('This recipe is now private.')).toBeVisible();
  await saver.getByRole('link', { name: renamed }).click();
  await expect(
    saver.getByRole('heading', { level: 1, name: 'Recipe not available' }),
  ).toBeVisible();
  await saver.getByRole('link', { name: 'Back to Saved' }).click();
  await expect(saver.getByRole('heading', { name: 'No saved recipes yet' })).toBeVisible();

  // Publishing it again does not bring the bookmark back.
  await publishRecipeViaUi(page);
  await saver.reload();
  await expect(saver.getByRole('heading', { name: 'No saved recipes yet' })).toBeVisible();

  // Journey 6: a saved recipe is deleted.
  await saver.goto(secondUrl);
  await bookmarkRecipeViaUi(saver);
  await navLink(saver, 'Saved').click();
  await expect(saver.getByRole('link', { name: second })).toBeVisible();
  await page.goto(secondUrl);
  await page.getByRole('button', { name: 'Delete', exact: true }).click();
  await page.getByRole('dialog').getByRole('button', { name: 'Delete recipe' }).click();
  await expect(page.getByText('Recipe deleted.')).toBeVisible();
  await saver.reload();
  await expect(saver.getByRole('heading', { name: 'No saved recipes yet' })).toBeVisible();
  await saver.context().close();
});

import { expect, type Page, test } from '@playwright/test';
import {
  bookmarkRecipeViaUi,
  navLink,
  openAccountSettings,
  openAnonymousPage,
  openMyRecipeViaUi,
  openProfile,
  publishRecipeViaUi,
  registerViaUi,
  saveRecipeViaUi,
  uniqueUsername,
} from './helpers';

const heading = (page: Page, name: string) => page.getByRole('heading', { level: 1, name });
const creatorLink = (page: Page, username: string) =>
  page.getByRole('link', { name: `${username}, view profile` });

// 007 SC-001, SC-006: find a creator's profile from their recipe, and keep it accurate.
test('reach a profile from a recipe, Explore and Saved, and follow a rename', async ({
  page,
  browser,
}) => {
  test.setTimeout(120_000);
  const cook = uniqueUsername('Profiled');
  const renamed = uniqueUsername('Rebranded');
  const shared = `Profile paneer ${cook}`;
  const secret = `Secret dal ${cook}`;
  await registerViaUi(page, cook);
  await saveRecipeViaUi(page, shared, 'Veg');
  await saveRecipeViaUi(page, secret, 'Veg');
  const recipeUrl = await openMyRecipeViaUi(page, shared);
  await publishRecipeViaUi(page);

  // SC-001: one action from the recipe to the profile and its recipes, in under 2 s.
  const visitor = await openAnonymousPage(browser);
  await visitor.goto(recipeUrl);
  await expect(creatorLink(visitor, cook)).toBeVisible();
  const start = Date.now();
  await creatorLink(visitor, cook).click();
  await expect(heading(visitor, cook)).toBeVisible();
  await expect(visitor.getByRole('link', { name: shared })).toBeVisible();
  expect(Date.now() - start).toBeLessThan(2_000);

  // Only the public recipe is listed or counted.
  await expect(visitor.getByText('1 published recipe', { exact: true })).toBeVisible();
  await expect(visitor.getByRole('main')).not.toContainText(secret);

  // A recipe opened from the profile leads back to it.
  await visitor.getByRole('link', { name: shared }).click();
  await expect(heading(visitor, shared)).toBeVisible();
  await visitor.getByRole('link', { name: `Back to ${cook}’s profile` }).click();
  await expect(heading(visitor, cook)).toBeVisible();

  // The creator link on an Explore card.
  await visitor.goto('/explore');
  await visitor.getByLabel('Search recipes').fill(shared);
  await expect(visitor.getByTestId('explore-announcement')).toHaveText('1 recipe shown');
  await creatorLink(visitor, cook).click();
  await expect(heading(visitor, cook)).toBeVisible();

  // The creator link on a Saved card.
  const saver = await openAnonymousPage(browser);
  await registerViaUi(saver, uniqueUsername('Admirer'));
  await saver.goto(recipeUrl);
  await bookmarkRecipeViaUi(saver);
  await navLink(saver, 'Saved').click();
  await creatorLink(saver, cook).click();
  await expect(heading(saver, cook)).toBeVisible();
  await saver.context().close();

  // The owner's Profile shows what everyone sees, plus the way to the account.
  await navLink(page, 'Profile').click();
  await expect(heading(page, cook)).toBeVisible();
  await expect(page.getByText('1 published recipe', { exact: true })).toBeVisible();
  await expect(page.getByRole('main')).not.toContainText(secret);
  await expect(page.getByRole('button', { name: 'Log out' })).toBeVisible();

  // After a rename the old address is gone and the new one works.
  await openAccountSettings(page);
  await page.getByLabel('New username').fill(renamed);
  await page.getByRole('button', { name: 'Save username' }).click();
  await expect(page.getByText(`Username changed to ${renamed}`)).toBeVisible();

  await visitor.goto(`/cooks/${cook}`);
  await expect(heading(visitor, 'Profile not found')).toBeVisible();
  await expect(visitor.getByRole('link', { name: 'Go to Explore' })).toBeVisible();
  await openProfile(visitor, renamed);
  await visitor.getByRole('link', { name: shared }).click();
  await expect(heading(visitor, shared)).toBeVisible();
  await expect(creatorLink(visitor, renamed)).toBeVisible();
  await visitor.context().close();
});

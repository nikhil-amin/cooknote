import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { expect, test } from '@playwright/test';
import {
  bookmarkRecipeViaUi,
  loginAsAdmin,
  loginViaUi,
  navLink,
  openAnonymousPage,
  openMyRecipeViaUi,
  openProfile,
  PASSWORD,
  publishRecipeViaUi,
  registerViaUi,
  openEntryViaUi,
  recipeText,
  saveRecipeViaUi,
  submitRecipeViaUi,
  uniqueUsername,
  waitForStatusText,
} from './helpers';

const DISH = path.join(path.dirname(fileURLToPath(import.meta.url)), 'fixtures', 'dish.jpg');

// Critical journey §7.9 (FR-AUTH-15 to FR-AUTH-17, BR-06): delete an account and confirm that
// everything it left behind is gone, as seen by a visitor, another user and an administrator.
// What no one else can observe (private recipes, the user's own bookmarks, rows and files) is
// checked at the database and file level by AccountDeletionIT and PhotoLifecycleIT. Needs
// COOKNOTE_FAKE_ANALYZER_FAILURE_SIMULATION=true and an existing administrator.
test('delete an account and confirm all associated data is removed', async ({ page, browser }) => {
  test.setTimeout(180_000);
  const cook = uniqueUsername('Leaving');
  const shared = `Farewell paneer ${cook}`;
  const kept = `Private dal ${cook}`;
  const marker = uniqueUsername('Unfinished');

  // The cook builds up data of every kind: a public recipe with a photo, a private recipe and a
  // submission whose analysis failed.
  await registerViaUi(page, cook);
  await saveRecipeViaUi(page, shared, 'Veg');
  await saveRecipeViaUi(page, kept, 'Veg');
  const recipeUrl = await openMyRecipeViaUi(page, shared);
  const chooser = page.waitForEvent('filechooser');
  await page.getByRole('button', { name: 'Add photo' }).click();
  await (await chooser).setFiles(DISH);
  const photo = page.getByRole('img', { name: `Photo of ${shared}` });
  await expect(photo).toBeVisible();
  const photoUrl = new URL((await photo.getAttribute('src')) ?? '', page.url()).toString();
  await publishRecipeViaUi(page);
  const stuck = recipeText(`${marker} paneer`);
  await submitRecipeViaUi(page, { ...stuck, method: `${stuck.method}\n#fake:provider-error` });
  await openEntryViaUi(page, stuck.title);
  await waitForStatusText(page, 'The AI review failed.');

  // Another user saves the public recipe.
  const fan = await openAnonymousPage(browser);
  await registerViaUi(fan, uniqueUsername('Fan'));
  await fan.goto(recipeUrl);
  await bookmarkRecipeViaUi(fan);
  await navLink(fan, 'Saved').click();
  await expect(fan.getByRole('link', { name: shared })).toBeVisible();

  // A visitor sees the recipe, its photo, the profile and the Explore entry.
  const visitor = await openAnonymousPage(browser);
  await visitor.goto(recipeUrl);
  await expect(visitor.getByRole('heading', { level: 1, name: shared })).toBeVisible();
  expect((await visitor.request.get(photoUrl)).status()).toBe(200);
  await openProfile(visitor, cook);
  await expect(visitor.getByRole('link', { name: shared })).toBeVisible();
  await visitor.goto(`/explore?q=${encodeURIComponent(shared)}`);
  await expect(visitor.getByRole('link', { name: shared })).toBeVisible();

  // An administrator sees the failed submission.
  const admin = await openAnonymousPage(browser);
  await loginAsAdmin(admin);
  await admin.getByRole('link', { name: 'View failed submissions' }).click();
  await admin.getByRole('link', { name: new RegExp(`^${marker}`) }).click();
  await expect(admin.getByRole('heading', { level: 1, name: 'Submission details' })).toBeVisible();
  const submissionUrl = admin.url();

  // The cook is also signed in on a second device.
  const otherDevice = await openAnonymousPage(browser);
  await loginViaUi(otherDevice, cook);

  // The cook deletes the account, after the warning and their password (FR-AUTH-15, FR-AUTH-16).
  await page.goto('/account/delete');
  await expect(
    page.getByText('Deleting your account is permanent and cannot be undone.'),
  ).toBeVisible();
  await page.getByLabel('Password', { exact: true }).fill(PASSWORD);
  await page.getByRole('button', { name: 'Delete my account' }).click();
  await expect(page).toHaveURL(/\/login/);
  await expect(page.getByText('Your account has been deleted.')).toBeVisible();

  // Every session ended, not only the one that deleted the account.
  await navLink(otherDevice, 'Saved').click();
  await expect(otherDevice).toHaveURL(/\/login/);
  await otherDevice.context().close();

  // The public recipe, its photo, the profile and the Explore entry are gone for a visitor.
  await visitor.goto(recipeUrl);
  await expect(
    visitor.getByRole('heading', { level: 1, name: 'Recipe not available' }),
  ).toBeVisible();
  expect((await visitor.request.get(photoUrl)).status()).toBe(404);
  await visitor.goto(`/cooks/${cook}`);
  await expect(visitor.getByRole('heading', { level: 1, name: 'Profile not found' })).toBeVisible();
  await visitor.goto(`/explore?q=${encodeURIComponent(shared)}`);
  await expect(visitor.getByText('No recipes match your search.')).toBeVisible();
  await visitor.context().close();

  // The other user's bookmark is gone.
  await fan.reload();
  await expect(fan.getByRole('heading', { name: 'No saved recipes yet' })).toBeVisible();
  await fan.context().close();

  // The submission is gone for the administrator too.
  await admin.goto(submissionUrl);
  await expect(
    admin.getByRole('heading', { level: 1, name: 'This submission no longer exists' }),
  ).toBeVisible();
  await admin.goto('/admin/submissions?status=FAILED');
  // Wait for the list to load before checking what is missing from it.
  await expect(
    admin
      .getByRole('table', { name: 'Failed submissions' })
      .or(admin.getByText('No failed submissions right now.')),
  ).toBeVisible();
  await expect(admin.getByRole('link', { name: new RegExp(`^${marker}`) })).toHaveCount(0);
  await admin.context().close();

  // The username is free again, and the new account inherits nothing (BR-01).
  await registerViaUi(page, cook);
  await expect(page.getByText('You haven’t saved any recipes yet.')).toBeVisible();
  await expect(page.getByRole('link', { name: shared })).toHaveCount(0);
  await expect(page.getByRole('link', { name: kept })).toHaveCount(0);
  await navLink(page, 'Saved').click();
  await expect(page.getByRole('heading', { name: 'No saved recipes yet' })).toBeVisible();
});

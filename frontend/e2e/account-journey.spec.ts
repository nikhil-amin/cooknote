import { expect, test } from '@playwright/test';
import {
  loginViaUi,
  myRecipesHeading,
  NEW_PASSWORD,
  openAccountSettings,
  PASSWORD,
  registerViaUi,
  uniqueUsername,
} from './helpers';

// Spec US1–US5 end to end (SC-001, SC-002, FR-016, FR-020).
test('account journey: register, log out, log in, rename, change password, delete', async ({
  page,
  browser,
}) => {
  const username = uniqueUsername('Journey');
  const renamed = uniqueUsername('Renamed');

  // Register → My Recipes (SC-001: under 60 s).
  const registerStart = Date.now();
  await registerViaUi(page, username);
  expect(Date.now() - registerStart).toBeLessThan(60_000);
  await expect(page).toHaveURL(/\/$/);

  // Log out; Back must not show protected content (US2 scenario 3). Visit a protected page
  // first so it is in the history behind the logout.
  await openAccountSettings(page);
  await page.getByRole('button', { name: 'Log out' }).click();
  await expect(page).toHaveURL(/\/login/);
  // Behind are the personal profile, which asks for a login, and then the home address, which
  // shows a signed-out visitor Explore (005 FR-025).
  await page.goBack();
  await expect(page).toHaveURL(/\/login\?returnTo=%2Fprofile$/);
  await expect(page.getByRole('button', { name: 'Log out' })).toHaveCount(0);
  await page.goBack();
  await expect(page).toHaveURL(/\/explore$/);
  await expect(page.getByRole('heading', { level: 1, name: 'Explore' })).toBeVisible();
  await expect(myRecipesHeading(page)).toHaveCount(0);
  await expect(page.getByRole('heading', { name: 'Account settings' })).toHaveCount(0);

  // Log in (SC-002: under 15 s); nothing is kept in web storage.
  const loginStart = Date.now();
  await loginViaUi(page, username);
  expect(Date.now() - loginStart).toBeLessThan(15_000);
  const storage = await page.evaluate(() => ({
    local: window.localStorage.length,
    session: window.sessionStorage.length,
  }));
  expect(storage).toEqual({ local: 0, session: 0 });

  // Rename.
  await openAccountSettings(page);
  await page.getByLabel('New username').fill(renamed);
  await page.getByRole('button', { name: 'Check availability' }).click();
  await expect(page.getByText(`${renamed} is available.`)).toBeVisible();
  await page.getByRole('button', { name: 'Save username' }).click();
  await expect(page.getByText(`Username changed to ${renamed}`)).toBeVisible();

  // A second device, signed in before the password change.
  const otherContext = await browser.newContext();
  const otherPage = await otherContext.newPage();
  await loginViaUi(otherPage, renamed);
  await openAccountSettings(otherPage);

  // Change password: this device continues, the other is signed out (FR-020).
  await page.getByRole('link', { name: 'Change password' }).click();
  await page.getByLabel('Current password').fill(PASSWORD);
  await page.getByLabel('New password', { exact: true }).fill(NEW_PASSWORD);
  await page.getByLabel('Confirm new password').fill(NEW_PASSWORD);
  await page.getByRole('button', { name: 'Change password' }).click();
  await expect(
    page.getByText('Password changed. Other devices have been signed out.'),
  ).toBeVisible();

  await otherPage.getByLabel('New username').fill(uniqueUsername('Probe'));
  await otherPage.getByRole('button', { name: 'Check availability' }).click();
  await expect(otherPage).toHaveURL(/\/login\?.*ended=1/);
  await expect(otherPage.getByText('Your session has ended. Please log in again.')).toBeVisible();
  await otherContext.close();

  // Delete.
  await page.goto('/account/delete');
  await expect(
    page.getByText('Deleting your account is permanent and cannot be undone.'),
  ).toBeVisible();
  await page.getByLabel('Password', { exact: true }).fill(NEW_PASSWORD);
  await page.getByRole('button', { name: 'Delete my account' }).click();
  await expect(page).toHaveURL(/\/login/);
  await expect(page.getByText('Your account has been deleted.')).toBeVisible();

  // The original username is free again.
  await registerViaUi(page, username);
});

import { expect, test } from '@playwright/test';
import { NEW_PASSWORD, PASSWORD, tabTo, uniqueUsername } from './helpers';

// SC-008: the account flows work with the keyboard alone, with visible focus on each step.
test('register, change password and log out using only the keyboard', async ({ page }) => {
  const username = uniqueUsername('Keys');
  await page.goto('/register');

  await tabTo(page, page.getByLabel('Username'));
  await page.keyboard.type(username);
  await tabTo(page, page.getByLabel('Password', { exact: true }));
  await page.keyboard.type(PASSWORD);
  await tabTo(page, page.getByLabel('Confirm password'));
  await page.keyboard.type(PASSWORD);
  await tabTo(page, page.getByRole('button', { name: 'Create account' }));
  await page.keyboard.press('Enter');
  await expect(page.getByText(`Signed in as ${username}`)).toBeVisible();

  await tabTo(page, page.getByRole('link', { name: 'Account settings' }));
  await page.keyboard.press('Enter');
  await expect(page.getByRole('heading', { level: 1, name: 'Account settings' })).toBeVisible();

  await tabTo(page, page.getByRole('link', { name: 'Change password' }));
  await page.keyboard.press('Enter');
  await expect(page.getByRole('heading', { level: 1, name: 'Change password' })).toBeVisible();

  await tabTo(page, page.getByLabel('Current password'));
  await page.keyboard.type(PASSWORD);
  await tabTo(page, page.getByLabel('New password', { exact: true }));
  await page.keyboard.type(NEW_PASSWORD);
  await tabTo(page, page.getByLabel('Confirm new password'));
  await page.keyboard.type(NEW_PASSWORD);
  await tabTo(page, page.getByRole('button', { name: 'Change password' }));
  await page.keyboard.press('Enter');
  await expect(
    page.getByText('Password changed. Other devices have been signed out.'),
  ).toBeVisible();

  await page.goto('/');
  await tabTo(page, page.getByRole('button', { name: 'Log out' }));
  await page.keyboard.press('Enter');
  await expect(page).toHaveURL(/\/login/);
});

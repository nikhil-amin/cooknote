import { expect, test } from '@playwright/test';
import {
  expectVisibleFocus,
  FR_AI_01_EXAMPLE,
  NEW_PASSWORD,
  PASSWORD,
  registerViaUi,
  tabTo,
  uniqueUsername,
} from './helpers';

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

// SC-011: Add Recipe and the review work with the keyboard alone, including reordering.
test('add a recipe, reorder, remove and save the draft using only the keyboard', async ({
  page,
}) => {
  await registerViaUi(page, uniqueUsername('KeyCook'));

  await tabTo(page, page.getByRole('link', { name: 'Add Recipe' }));
  await page.keyboard.press('Enter');
  await expect(page.getByRole('heading', { level: 1, name: 'Add a recipe' })).toBeVisible();
  await tabTo(page, page.getByLabel('Recipe description'));
  await page.keyboard.insertText(FR_AI_01_EXAMPLE);
  await tabTo(page, page.getByRole('button', { name: 'Analyse Recipe' }));
  await page.keyboard.press('Enter');

  const review = page.getByRole('link', { name: 'Review draft' });
  await expect(review).toBeVisible({ timeout: 10_000 });
  await tabTo(page, review);
  await page.keyboard.press('Enter');
  await expect(page.getByRole('heading', { level: 1, name: 'Review your recipe' })).toBeVisible();

  await tabTo(page, page.getByLabel('Recipe name'));
  await page.keyboard.press('Control+A');
  await page.keyboard.type('Keyboard curry');

  const moveTomatoesUp = page.getByRole('button', { name: 'Move up tomatoes' });
  await tabTo(page, moveTomatoesUp, 80);
  await page.keyboard.press('Enter');
  await expect(page.getByRole('group', { name: 'Ingredient 1' }).getByLabel('Name')).toHaveValue(
    'tomatoes',
  );
  await expect(moveTomatoesUp).toBeFocused();
  await expectVisibleFocus(moveTomatoesUp);

  await tabTo(page, page.getByRole('button', { name: 'Remove step 6' }), 120);
  await page.keyboard.press('Enter');
  await expect(page.getByLabel('Step 6')).toHaveCount(0);
  await expect(page.getByRole('button', { name: 'Add step' })).toBeFocused();

  await tabTo(page, page.getByRole('button', { name: 'Save Recipe' }), 80);
  await page.keyboard.press('Enter');
  await expect(page.getByText('Recipe saved. Only you can see it.')).toBeVisible();
});

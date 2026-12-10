import { expect, test } from '@playwright/test';
import {
  expectVisibleFocus,
  FR_AI_01_EXAMPLE,
  myRecipesHeading,
  navLink,
  NEW_PASSWORD,
  PASSWORD,
  registerViaUi,
  saveRecipeViaUi,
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
  await expect(myRecipesHeading(page)).toBeVisible();

  await tabTo(page, navLink(page, 'Account'));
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

  await page.goto('/account');
  await tabTo(page, page.getByRole('button', { name: 'Log out' }));
  await page.keyboard.press('Enter');
  await expect(page).toHaveURL(/\/login/);
});

// SC-011: Add Recipe and the review work with the keyboard alone, including reordering.
test('add a recipe, reorder, remove and save the draft using only the keyboard', async ({
  page,
}) => {
  await registerViaUi(page, uniqueUsername('KeyCook'));

  await tabTo(page, navLink(page, 'Add Recipe'));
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

// 004 SC-010: find, open, edit and delete a recipe using only the keyboard.
test('manage recipes using only the keyboard', async ({ page }) => {
  test.setTimeout(60_000);
  await registerViaUi(page, uniqueUsername('KeyManage'));
  await saveRecipeViaUi(page, 'Butter chicken', 'Non-veg');
  await saveRecipeViaUi(page, 'Dal tadka', 'Veg');
  await page.goto('/');
  await expect(page.getByRole('link', { name: 'Dal tadka' })).toBeVisible();

  // The skip link jumps past the navigation.
  const skip = page.getByRole('link', { name: 'Skip to content' });
  await tabTo(page, skip);
  await page.keyboard.press('Enter');
  await expect(page.getByRole('main')).toBeFocused();

  // US3: filter with the arrow keys, then search.
  await tabTo(page, page.getByRole('radio', { name: 'All' }));
  await page.keyboard.press('ArrowRight');
  await expect(page.getByRole('radio', { name: 'Veg', exact: true })).toBeChecked();
  await expect(page.getByRole('link', { name: 'Butter chicken' })).toHaveCount(0);
  await page.keyboard.press('ArrowLeft');
  await expect(page.getByRole('link', { name: 'Butter chicken' })).toBeVisible();
  await page.keyboard.press('Shift+Tab');
  await expect(page.getByLabel('Search recipes')).toBeFocused();
  await page.keyboard.type('dal');
  await expect(page.getByRole('link', { name: 'Butter chicken' })).toHaveCount(0);

  // US1: open it.
  await tabTo(page, page.getByRole('link', { name: 'Dal tadka' }));
  await page.keyboard.press('Enter');
  await expect(page.getByRole('heading', { level: 1, name: 'Dal tadka' })).toBeFocused();

  // US2: edit it.
  await tabTo(page, page.getByRole('link', { name: 'Edit' }));
  await page.keyboard.press('Enter');
  await tabTo(page, page.getByLabel('Recipe name'));
  await page.keyboard.press('Control+A');
  await page.keyboard.type('Dal fry');
  await tabTo(page, page.getByRole('button', { name: 'Save changes' }), 120);
  await page.keyboard.press('Enter');
  await expect(page.getByText('Changes saved.')).toBeVisible();

  // US4: Escape closes the dialog and returns focus; confirming deletes.
  const remove = page.getByRole('button', { name: 'Delete', exact: true });
  await tabTo(page, remove);
  await page.keyboard.press('Enter');
  const dialog = page.getByRole('dialog', { name: 'Delete this recipe?' });
  await expect(dialog.getByRole('button', { name: 'Cancel' })).toBeFocused();
  await page.keyboard.press('Escape');
  await expect(dialog).toBeHidden();
  await expect(remove).toBeFocused();
  await expectVisibleFocus(remove);
  await page.keyboard.press('Enter');
  await tabTo(page, dialog.getByRole('button', { name: 'Delete recipe' }), 4);
  await page.keyboard.press('Enter');
  await expect(page.getByText('Recipe deleted.')).toBeVisible();
  await expect(page.getByRole('link', { name: 'Dal fry' })).toHaveCount(0);
});

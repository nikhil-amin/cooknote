import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { expect, test } from '@playwright/test';
import {
  bookmarkRecipeViaUi,
  expectVisibleFocus,
  adminCredentials,
  FR_AI_01_EXAMPLE,
  FR_AI_01_INGREDIENTS,
  myRecipesHeading,
  openEntryViaUi,
  navLink,
  NEW_PASSWORD,
  openAnonymousPage,
  openMyRecipeViaUi,
  PASSWORD,
  publishRecipeViaUi,
  recipeText,
  registerViaUi,
  saveRecipeViaUi,
  submitRecipeViaUi,
  tabTo,
  uniqueUsername,
  waitForStatusText,
  uniqueOnce,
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

  await tabTo(page, navLink(page, 'Profile'));
  await page.keyboard.press('Enter');
  await expect(page.getByRole('heading', { level: 1, name: username })).toBeFocused();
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

  await page.goto('/account');
  await tabTo(page, page.getByRole('button', { name: 'Log out' }));
  await page.keyboard.press('Enter');
  await expect(page).toHaveURL(/\/login/);
});

// SC-011: Add Recipe and the recipe editor work with the keyboard alone, including reordering.
test('add a recipe, then reorder and remove in the editor, using only the keyboard', async ({
  page,
}) => {
  await registerViaUi(page, uniqueUsername('KeyCook'));

  await tabTo(page, navLink(page, 'Add Recipe'));
  await page.keyboard.press('Enter');
  await expect(page.getByRole('heading', { level: 1, name: 'Add a recipe' })).toBeVisible();
  await tabTo(page, page.getByLabel('Title'));
  await page.keyboard.type('Keyboard curry');
  await tabTo(page, page.getByLabel('Ingredients'));
  await page.keyboard.insertText(FR_AI_01_INGREDIENTS);
  await tabTo(page, page.getByLabel('Method'));
  await page.keyboard.insertText(FR_AI_01_EXAMPLE);
  await tabTo(page, page.getByRole('button', { name: 'Add recipe' }));
  await page.keyboard.press('Enter');

  const card = page.getByRole('link', { name: 'Keyboard curry', exact: true });
  await expect(card).toBeVisible({ timeout: 10_000 });
  await tabTo(page, card);
  await page.keyboard.press('Enter');
  await expect(page.getByRole('heading', { level: 1, name: 'Keyboard curry' })).toBeFocused();
  await tabTo(page, page.getByRole('link', { name: 'Edit' }));
  await page.keyboard.press('Enter');
  await expect(page.getByLabel('Recipe name')).toHaveValue('Keyboard curry');

  const moveTomatoesUp = page.getByRole('button', { name: 'Move up three tomatoes' });
  await tabTo(page, moveTomatoesUp, 80);
  await page.keyboard.press('Enter');
  await expect(page.getByRole('group', { name: 'Ingredient 1' }).getByLabel('Name')).toHaveValue(
    'three tomatoes',
  );
  await expect(moveTomatoesUp).toBeFocused();
  await expectVisibleFocus(moveTomatoesUp);

  await tabTo(page, page.getByRole('button', { name: 'Remove step 6' }), 120);
  await page.keyboard.press('Enter');
  await expect(page.getByLabel('Step 6')).toHaveCount(0);
  await expect(page.getByRole('button', { name: 'Add step' })).toBeFocused();

  await tabTo(page, page.getByRole('button', { name: 'Save changes' }), 80);
  await page.keyboard.press('Enter');
  await expect(page.getByText('Changes saved.')).toBeVisible();
});

// 005 SC-009: publish and share, browse, search and filter, and make private, keyboard only.
test('publish, browse, search and make private using only the keyboard', async ({
  page,
  context,
  browser,
}) => {
  test.setTimeout(90_000);
  await context.grantPermissions(['clipboard-read', 'clipboard-write']);
  const username = uniqueUsername('KeyShare');
  const name = `Keyboard soup ${username}`;
  await registerViaUi(page, username);
  await saveRecipeViaUi(page, name, 'Veg');
  await page.goto('/');
  await expect(page.getByRole('link', { name })).toBeVisible();
  await tabTo(page, page.getByRole('link', { name }));
  await page.keyboard.press('Enter');
  await expect(page.getByRole('heading', { level: 1, name })).toBeFocused();

  // US1: publish and copy the link. Focus moves to the line that says what changed.
  await tabTo(page, page.getByRole('button', { name: 'Make public' }));
  await page.keyboard.press('Enter');
  await expect(page.getByTestId('visibility-status')).toBeFocused();
  await expect(page.getByTestId('visibility-status')).toContainText('Public');
  await tabTo(page, page.getByRole('button', { name: 'Copy link' }));
  await page.keyboard.press('Enter');
  await expect(page.getByText('Link copied.')).toBeVisible();

  // US2: a visitor skips the header and opens the recipe from Explore.
  const visitor = await openAnonymousPage(browser);
  await visitor.goto('/explore');
  await expect(visitor.getByRole('link', { name })).toBeVisible();
  const skip = visitor.getByRole('link', { name: 'Skip to content' });
  // Round the whole page to the top: a full page of cards has two links each.
  await tabTo(visitor, skip, 80);
  await visitor.keyboard.press('Enter');
  await expect(visitor.getByRole('main')).toBeFocused();

  // US4: search, then filter with the arrow keys.
  await tabTo(visitor, visitor.getByLabel('Search recipes'));
  await visitor.keyboard.type(name);
  await expect(visitor.getByTestId('explore-announcement')).toHaveText('1 recipe shown');
  await tabTo(visitor, visitor.getByRole('radio', { name: 'All' }));
  await visitor.keyboard.press('ArrowRight');
  await expect(visitor.getByRole('radio', { name: 'Veg', exact: true })).toBeChecked();
  await visitor.keyboard.press('ArrowRight');
  await expect(visitor.getByText('No recipes match your search.')).toBeVisible();
  await visitor.keyboard.press('ArrowLeft');
  await expect(visitor.getByRole('link', { name })).toBeVisible();
  await tabTo(visitor, visitor.getByRole('link', { name }));
  await visitor.keyboard.press('Enter');
  await expect(visitor.getByRole('heading', { level: 1, name })).toBeFocused();
  await visitor.context().close();

  // US3: Escape keeps the recipe public and returns focus; confirming makes it private.
  const makePrivate = page.getByRole('button', { name: 'Make private' });
  await page.keyboard.press('Shift+Tab');
  await expect(makePrivate).toBeFocused();
  await page.keyboard.press('Enter');
  const dialog = page.getByRole('dialog', { name: 'Make this recipe private?' });
  await expect(dialog.getByRole('button', { name: 'Cancel' })).toBeFocused();
  await page.keyboard.press('Escape');
  await expect(dialog).toBeHidden();
  await expect(makePrivate).toBeFocused();
  await expectVisibleFocus(makePrivate);
  await page.keyboard.press('Enter');
  await tabTo(page, dialog.getByRole('button', { name: 'Make private' }), 4);
  await page.keyboard.press('Enter');
  await expect(page.getByText('This recipe is now private.')).toBeVisible();
  await expect(page.getByTestId('visibility-status')).toContainText('Private');
});

// 005 FR-016: Load more by keyboard. The pages are answered by the test, so there are always two.
test('load more of Explore using only the keyboard', async ({ page }) => {
  const recipe = (n: number) => ({
    id: `00000000-0000-0000-0000-${String(n).padStart(12, '0')}`,
    name: `Recipe ${String(n)}`,
    classification: 'VEG',
    totalMinutes: 30,
    creatorUsername: 'someone',
    photo: null,
  });
  await page.route(
    (url) => url.pathname === '/api/v1/public/recipes',
    (route) => {
      const first = !new URL(route.request().url()).searchParams.has('cursor');
      return route.fulfill({
        json: first
          ? { items: [recipe(1), recipe(2)], nextCursor: 'next' }
          : { items: [recipe(3)], nextCursor: null },
      });
    },
  );
  await page.goto('/explore');
  await expect(page.getByRole('link', { name: 'Recipe 2' })).toBeVisible();

  await tabTo(page, page.getByRole('button', { name: 'Load more' }));
  await page.keyboard.press('Enter');

  await expect(page.getByRole('link', { name: 'Recipe 3' })).toBeVisible();
  await expect(page.getByTestId('explore-end')).toBeFocused();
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

// 007 SC-007: creator link, profile, recipe and back, then Profile, Account settings and Log out.
test('browse a profile and reach the account using only the keyboard', async ({
  page,
  browser,
}) => {
  test.setTimeout(90_000);
  const cook = uniqueUsername('KeyProfile');
  const name = `Keyboard korma ${cook}`;
  await registerViaUi(page, cook);
  await saveRecipeViaUi(page, name, 'Veg');
  const recipeUrl = await openMyRecipeViaUi(page, name);
  await publishRecipeViaUi(page);

  const visitor = await openAnonymousPage(browser);
  await visitor.goto(recipeUrl);
  const creator = visitor.getByRole('link', { name: `${cook}, view profile` });
  await expect(creator).toBeVisible();
  await tabTo(visitor, creator);
  await visitor.keyboard.press('Enter');
  await expect(visitor.getByRole('heading', { level: 1, name: cook })).toBeFocused();
  await tabTo(visitor, visitor.getByRole('link', { name }));
  await visitor.keyboard.press('Enter');
  await expect(visitor.getByRole('heading', { level: 1, name })).toBeFocused();
  await tabTo(visitor, visitor.getByRole('link', { name: `Back to ${cook}’s profile` }));
  await visitor.keyboard.press('Enter');
  await expect(visitor.getByRole('heading', { level: 1, name: cook })).toBeFocused();
  await visitor.context().close();

  await page.goto('/');
  await expect(page.getByRole('link', { name })).toBeVisible();
  await tabTo(page, navLink(page, 'Profile'));
  await page.keyboard.press('Enter');
  await expect(page.getByRole('heading', { level: 1, name: cook })).toBeFocused();
  await tabTo(page, page.getByRole('link', { name: 'Account settings' }));
  await page.keyboard.press('Enter');
  await expect(page.getByRole('heading', { level: 1, name: 'Account settings' })).toBeFocused();
  await tabTo(page, navLink(page, 'Profile'));
  await page.keyboard.press('Enter');
  await expect(page.getByRole('heading', { level: 1, name: cook })).toBeFocused();
  await tabTo(page, page.getByRole('button', { name: 'Log out' }));
  await page.keyboard.press('Enter');
  await expect(page).toHaveURL(/\/login/);
});

// 006 SC-008: save, open Saved, open a recipe and remove it using only the keyboard.
test('save a recipe and remove it from Saved using only the keyboard', async ({
  page,
  browser,
}) => {
  test.setTimeout(90_000);
  const cook = uniqueUsername('KeyCreator');
  const older = `Keyboard dal ${cook}`;
  const newer = `Keyboard rice ${cook}`;
  await registerViaUi(page, cook);
  await saveRecipeViaUi(page, older, 'Veg');
  await saveRecipeViaUi(page, newer, 'Veg');
  const olderUrl = await openMyRecipeViaUi(page, older);
  await publishRecipeViaUi(page);
  const newerUrl = await openMyRecipeViaUi(page, newer);
  await publishRecipeViaUi(page);

  const saver = await openAnonymousPage(browser);
  await registerViaUi(saver, uniqueUsername('KeyFan'));
  await saver.goto(olderUrl);
  await bookmarkRecipeViaUi(saver);

  // Save the second one with the keyboard; focus stays on the button.
  await saver.goto(newerUrl);
  const save = saver.getByRole('button', { name: `Save ${newer}` });
  await expect(save).toBeVisible();
  await tabTo(saver, save);
  await saver.keyboard.press('Enter');
  const unsave = saver.getByRole('button', { name: 'Remove from Saved', exact: true });
  await expect(unsave).toBeFocused();
  await expectVisibleFocus(unsave);

  await saver.goto('/saved');
  await expect(saver.getByRole('link', { name: newer })).toBeVisible();
  await tabTo(saver, saver.getByRole('link', { name: newer }));
  await saver.keyboard.press('Enter');
  await expect(saver.getByRole('heading', { level: 1, name: newer })).toBeFocused();
  await tabTo(saver, saver.getByRole('link', { name: 'Back to Saved' }));
  await saver.keyboard.press('Enter');
  await expect(saver.getByRole('heading', { level: 1, name: 'Saved recipes' })).toBeFocused();

  // Removing the newest moves focus to the next card; removing that one, to the empty state.
  await expect(saver.getByRole('link', { name: newer })).toBeVisible();
  await tabTo(saver, saver.getByRole('button', { name: `Remove from Saved: ${newer}` }));
  await saver.keyboard.press('Enter');
  const next = saver.getByRole('link', { name: older });
  await expect(next).toBeFocused();
  await expectVisibleFocus(next);
  await tabTo(saver, saver.getByRole('button', { name: `Remove from Saved: ${older}` }));
  await saver.keyboard.press('Enter');
  await expect(saver.getByRole('heading', { name: 'No saved recipes yet' })).toBeFocused();
  await saver.context().close();
});

// 008 FR-022: add a photo with a new recipe and on details, and use the remove dialog, by keyboard alone.
test('add, replace and remove a recipe photo using only the keyboard', async ({ page }) => {
  test.setTimeout(90_000);
  const dish = path.join(path.dirname(fileURLToPath(import.meta.url)), 'fixtures', 'dish.jpg');
  await registerViaUi(page, uniqueUsername('KeyPhoto'));
  await page.goto('/recipes/new');
  const text = recipeText('Keyboard paneer');
  await page.getByLabel('Title').fill(text.title);
  await page.getByLabel('Ingredients').fill(text.ingredients);
  await page.getByLabel('Method').fill(text.method);

  // Add Recipe: the picker's button opens the file chooser from the keyboard.
  await tabTo(page, page.getByRole('button', { name: 'Choose photo' }), 120);
  let chooser = page.waitForEvent('filechooser');
  await page.keyboard.press('Enter');
  await (await chooser).setFiles(dish);
  await expect(page.getByRole('img', { name: 'Preview of your photo' })).toBeVisible();
  await tabTo(page, page.getByRole('button', { name: 'Add recipe' }));
  await page.keyboard.press('Enter');
  await expect(page.getByRole('link', { name: text.title, exact: true })).toBeVisible({
    timeout: 10_000,
  });

  // Details: replace through the file chooser.
  await openMyRecipeViaUi(page, 'Keyboard paneer');
  const photo = page.getByRole('img', { name: 'Photo of Keyboard paneer' });
  await expect(photo).toBeVisible();
  const before = await photo.getAttribute('src');
  await tabTo(page, page.getByRole('button', { name: 'Replace photo' }));
  chooser = page.waitForEvent('filechooser');
  await page.keyboard.press('Enter');
  await (await chooser).setFiles(dish);
  await expect(photo).not.toHaveAttribute('src', before ?? '');

  // The remove dialog keeps focus inside, closes on Escape and returns focus.
  const remove = page.getByRole('button', { name: 'Remove photo' });
  await tabTo(page, remove);
  await page.keyboard.press('Enter');
  const dialog = page.getByRole('dialog', { name: 'Remove this photo?' });
  await expect(dialog.getByRole('button', { name: 'Keep photo' })).toBeFocused();
  for (let i = 0; i < 4; i++) {
    await page.keyboard.press('Tab');
    // Focus stays in the dialog, or leaves for the browser's own controls: never the page behind.
    expect(
      await dialog.evaluate(
        (element) =>
          document.activeElement === document.body || element.contains(document.activeElement),
      ),
    ).toBe(true);
  }
  await page.keyboard.press('Escape');
  await expect(dialog).toBeHidden();
  await expect(remove).toBeFocused();
  await expectVisibleFocus(remove);

  await page.keyboard.press('Enter');
  await tabTo(page, dialog.getByRole('button', { name: 'Remove photo' }), 4);
  await page.keyboard.press('Enter');
  await expect(photo).toHaveCount(0);
  await expect(page.getByRole('button', { name: 'Add photo' })).toBeFocused();
});

// 009 SC-009: the whole admin journey with the keyboard alone.
test('an administrator signs in and retries a failed analysis using only the keyboard', async ({
  page,
  browser,
}) => {
  test.setTimeout(90_000);
  const marker = uniqueUsername('KeyFail');
  const owner = await openAnonymousPage(browser);
  await registerViaUi(owner, uniqueUsername('KeyOwner'));
  const stuck = recipeText(`${marker} paneer`);
  await submitRecipeViaUi(owner, {
    ...stuck,
    method: `${stuck.method}\n${uniqueOnce('provider-error')}`,
  });
  await openEntryViaUi(owner, stuck.title);
  await waitForStatusText(owner, 'The AI review failed.');
  await owner.context().close();

  const { username, password } = adminCredentials();
  await page.goto('/login');
  await tabTo(page, page.getByLabel('Username'));
  await page.keyboard.type(username);
  await tabTo(page, page.getByLabel('Password', { exact: true }));
  await page.keyboard.type(password);
  await tabTo(page, page.getByRole('button', { name: 'Log in' }));
  await page.keyboard.press('Enter');
  await expect(page.getByRole('heading', { level: 1, name: 'Dashboard' })).toBeVisible();
  await expect(page.getByRole('link', { name: 'View failed submissions' })).toBeVisible();

  await tabTo(page, page.getByRole('button', { name: 'Refresh' }));
  await page.keyboard.press('Enter');
  await expect(page.getByText('Figures updated')).toBeAttached();

  const nav = page.getByRole('navigation', { name: 'Admin' });
  await page.goto('/admin');
  await tabTo(page, nav.getByRole('link', { name: 'AI analysis' }));
  await page.keyboard.press('Enter');
  await tabTo(page, page.getByRole('link', { name: new RegExp(`^${marker}`) }));
  await page.keyboard.press('Enter');
  await tabTo(page, page.getByRole('button', { name: 'Retry analysis' }));
  await page.keyboard.press('Enter');
  await expect(page.getByText('Analysis queued again.')).toBeVisible();

  await tabTo(page, nav.getByRole('link', { name: 'Change password' }));
  await page.keyboard.press('Enter');
  await tabTo(page, page.getByLabel('Current password'));
  await tabTo(page, page.getByRole('link', { name: 'Cancel' }));
  await page.keyboard.press('Enter');
  await tabTo(page, nav.getByRole('button', { name: 'Log out' }));
  await page.keyboard.press('Enter');
  await expect(page).toHaveURL(/\/login/);
});

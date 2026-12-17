import path from 'node:path';
import { fileURLToPath } from 'node:url';
import AxeBuilder from '@axe-core/playwright';
import { expect, type Page, test } from '@playwright/test';
import {
  bookmarkRecipeViaUi,
  loginAsAdmin,
  openAnonymousPage,
  openMyRecipeViaUi,
  openEntryViaUi,
  publishRecipeViaUi,
  recipeText,
  registerViaUi,
  saveRecipeViaUi,
  submitRecipeViaUi,
  uniqueUsername,
  waitForStatusText,
  uniqueOnce,
} from './helpers';

// WCAG 2.2 AA, no horizontal scrolling, primary action visible, 44 px touch targets.
// Also the narrowest supported phone, 320 px (WCAG 1.4.10 reflow).
const VIEWPORTS = [
  { name: 'narrow', width: 320, height: 640 },
  { name: 'mobile', width: 390, height: 844 },
  { name: 'desktop', width: 1280, height: 800 },
];

const WCAG_TAGS = ['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa', 'wcag22aa'];

interface Screen {
  path: string;
  primary: string;
  /** The primary action is a button unless stated. */
  primaryRole?: 'button' | 'link';
  /** Submits the form empty, to scan the screen with errors shown. */
  errorState?: boolean;
}

const ANONYMOUS: Screen[] = [
  { path: '/login', primary: 'Log in', errorState: true },
  { path: '/register', primary: 'Create account', errorState: true },
];

const SIGNED_IN: Screen[] = [
  { path: '/', primary: 'Add Recipe', primaryRole: 'link' },
  { path: '/account', primary: 'Save username', errorState: true },
  { path: '/account/password', primary: 'Change password', errorState: true },
  { path: '/account/delete', primary: 'Delete my account', errorState: true },
];

// The recipe screen that needs no data.
const RECIPE_SCREENS: Screen[] = [
  { path: '/recipes/new', primary: 'Add recipe', errorState: true },
];

async function checkScreen(page: Page, screen: Screen, label: string) {
  const primary = page
    .getByRole('main')
    .getByRole(screen.primaryRole ?? 'button', { name: screen.primary });
  await expect(primary).toBeVisible();
  await expectAccessible(page, label);

  if (screen.errorState === true) {
    await primary.click();
    await expect(page.locator('.form-summary')).toBeVisible();
    await expectAccessible(page, `${label} with errors`);
  }
}

async function expectAccessible(page: Page, label: string) {
  // Check the settled page. Cards fade and tilt in as they land (decision 0025), so a scan taken
  // mid-flight reports low contrast and a few pixels of sideways scroll that no reader sees once
  // the cards are down. The global reduced-motion rule switches every animation off, so what is
  // checked is the final state. Waiting for the animations to end can't work: the simmer pot and
  // steam loop forever. Motion stays off for the rest of this page: turning it back on would
  // restart every animation and catch the next check mid-flight again.
  await page.emulateMedia({ reducedMotion: 'reduce' });
  const results = await new AxeBuilder({ page }).withTags(WCAG_TAGS).analyze();
  expect(results.violations, `axe violations on ${label}`).toEqual([]);

  const overflow = await page.evaluate(
    () => document.documentElement.scrollWidth - document.documentElement.clientWidth,
  );
  expect(overflow, `horizontal scrolling on ${label}`).toBeLessThanOrEqual(0);

  const controls = page.locator('main button:visible, main a:visible, nav a:visible');
  for (const control of await controls.all()) {
    const box = await control.boundingBox();
    const name = (await control.textContent())?.trim() ?? '';
    expect(box, `bounding box of "${name}" on ${label}`).not.toBeNull();
    expect(box?.height ?? 0, `height of "${name}" on ${label}`).toBeGreaterThanOrEqual(44);
    expect(box?.width ?? 0, `width of "${name}" on ${label}`).toBeGreaterThanOrEqual(44);
  }
}

for (const viewport of VIEWPORTS) {
  test.describe(`${viewport.name} ${String(viewport.width)}×${String(viewport.height)}`, () => {
    test.use({ viewport: { width: viewport.width, height: viewport.height } });

    test('anonymous screens', async ({ page }) => {
      for (const screen of ANONYMOUS) {
        await page.goto(screen.path);
        await checkScreen(page, screen, `${screen.path} (${viewport.name})`);
      }
    });

    test('signed-in screens', async ({ page }) => {
      await registerViaUi(page, uniqueUsername('Axe'));
      for (const screen of SIGNED_IN) {
        await page.goto(screen.path);
        await checkScreen(page, screen, `${screen.path} (${viewport.name})`);
      }
    });
  });
}

// Add Recipe and every state of a recipe in review. Needs the backend to run with
// the app running against the simulated provider.
for (const viewport of VIEWPORTS) {
  test.describe(`AI recipe screens, ${viewport.name}`, () => {
    test.use({ viewport: { width: viewport.width, height: viewport.height } });

    test('add recipe, the In review group and recipe in review', async ({ page }) => {
      test.setTimeout(90_000);
      await registerViaUi(page, uniqueUsername('AxeCook'));
      const label = (name: string) => `${name} (${viewport.name})`;

      // Scan the form as it is with the live analyzer on. The settings are answered by
      // the test, so no provider is involved.
      await page.route(
        (url) => url.pathname === '/api/v1/submissions/settings',
        (route) =>
          route.fulfill({
            json: { maxEntryCharacters: 12000, aiProvider: 'Anthropic', aiLocal: false },
          }),
      );
      const notice = page.getByText('are sent to Anthropic, an AI provider', { exact: false });

      for (const screen of RECIPE_SCREENS) {
        await page.goto(screen.path);
        await checkScreen(page, screen, label(`${screen.path} empty`));
        await expect(notice).toBeVisible();
      }

      // The other notice, for a model on this server.
      const hosted = '**/api/v1/submissions/settings';
      await page.route(hosted, (route) =>
        route.fulfill({ json: { maxEntryCharacters: 12000, aiProvider: null, aiLocal: true } }),
      );
      await page.goto(RECIPE_SCREENS[0].path);
      await expect(
        page.getByText('analysed by an AI model on this server', { exact: false }),
      ).toBeVisible();
      await checkScreen(page, RECIPE_SCREENS[0], label('add recipe with a local model'));
      await page.unroute(hosted);

      const failing = recipeText('Failing paneer');
      await submitRecipeViaUi(page, {
        ...failing,
        method: `${failing.method}\n#sim:rule-violation`,
      });
      await openEntryViaUi(page, failing.title);
      await waitForStatusText(page, 'The AI review failed.');
      await expect(notice).toBeVisible();
      await checkScreen(page, { path: '', primary: 'Save changes' }, label('failed entry'));
      await page.getByRole('button', { name: 'Delete', exact: true }).click();
      await expect(page.getByRole('dialog', { name: 'Delete this recipe?' })).toBeVisible();
      await expectAccessible(page, label('delete entry dialog'));
      await page.keyboard.press('Escape');

      await saveRecipeViaUi(page, 'Paneer curry', 'Veg');
      await expectAccessible(page, label('My Recipes with an entry and a recipe'));

      // The read-only screen, answered by the test: a real analysis is over too quickly to scan.
      await page.route(
        (url) => /^\/api\/v1\/submissions\/[0-9a-f-]{36}$/.test(url.pathname),
        async (route) => {
          const response = await route.fetch();
          const body = (await response.json()) as Record<string, unknown>;
          await route.fulfill({
            response,
            json: {
              ...body,
              status: 'PROCESSING',
              editable: false,
              lockReason: 'ANALYSING',
              failure: null,
              retry: null,
            },
          });
        },
      );
      await openEntryViaUi(page, failing.title);
      await waitForStatusText(page, 'The AI is reviewing your recipe.');
      await expectAccessible(page, label('entry being reviewed'));
    });
  });
}

// Visibility on the details screen, the make-private dialog, Explore in each of its
// states and the public view.
for (const viewport of VIEWPORTS) {
  test.describe(`publishing and Explore screens, ${viewport.name}`, () => {
    const size = { width: viewport.width, height: viewport.height };
    test.use({ viewport: size });

    test('visibility, dialog, Explore states and public view', async ({ page, browser }) => {
      test.setTimeout(90_000);
      const username = uniqueUsername('AxeShare');
      const name = `Axe curry ${username}`;
      const label = (screen: string) => `${screen} (${viewport.name})`;
      await registerViaUi(page, username);
      await saveRecipeViaUi(page, name, 'Veg');
      const recipeUrl = await openMyRecipeViaUi(page, name);
      await expect(page.getByRole('button', { name: 'Make public' })).toBeVisible();
      await expectAccessible(page, label('private recipe details'));

      await publishRecipeViaUi(page);
      await expect(page.getByRole('button', { name: 'Copy link' })).toBeVisible();
      await expectAccessible(page, label('public recipe details'));

      await page.getByRole('button', { name: 'Make private' }).click();
      const dialog = page.getByRole('dialog', { name: 'Make this recipe private?' });
      await expect(dialog).toBeVisible();
      await expectAccessible(page, label('make-private dialog'));
      // axe reports text in its own background colour as "incomplete", not as a violation.
      // The destructive action is outlined in the error colour until it is focused.
      await expect(dialog.getByRole('button', { name: 'Make private' })).toHaveCSS(
        'color',
        'rgb(138, 42, 31)',
      );
      await page.keyboard.press('Escape');

      await page.goto('/explore');
      await expect(page.getByRole('link', { name })).toBeVisible();
      await expectAccessible(page, label('Explore, signed in'));

      const visitor = await openAnonymousPage(browser, { viewport: size });
      await visitor.goto('/explore');
      await expect(visitor.getByRole('link', { name })).toBeVisible();
      await expectAccessible(visitor, label('Explore with results'));
      await expect(visitor.getByRole('link', { name: 'Register' })).toHaveCSS(
        'color',
        'rgb(255, 255, 255)',
      );

      await visitor.getByLabel('Search recipes').fill(name);
      await expect(visitor.getByTestId('explore-end')).toBeVisible();
      await expect(visitor.getByRole('link', { name })).toBeVisible();
      await expectAccessible(visitor, label('Explore at the end'));

      await visitor.getByLabel('Search recipes').fill(`nothing ${username}`);
      await expect(visitor.getByText('No recipes match your search.')).toBeVisible();
      await expectAccessible(visitor, label('Explore with no results'));

      // The database is shared between runs, so "nothing shared" is answered by the test.
      await visitor.route(
        (url) => url.pathname === '/api/v1/public/recipes',
        (route) => route.fulfill({ json: { items: [], nextCursor: null } }),
      );
      await visitor.goto('/explore');
      await expect(visitor.getByText('No recipes have been shared yet.')).toBeVisible();
      await expectAccessible(visitor, label('Explore with nothing shared'));

      await visitor.goto(recipeUrl);
      await expect(visitor.getByRole('heading', { level: 1, name })).toBeVisible();
      await expectAccessible(visitor, label('public recipe view'));

      await visitor.goto('/recipes/00000000-0000-0000-0000-000000000000');
      await expect(
        visitor.getByRole('heading', { level: 1, name: 'Recipe not available' }),
      ).toBeVisible();
      await expectAccessible(visitor, label('recipe not available'));
      await visitor.context().close();
    });
  });
}

// A profile with recipes, an empty one, not found and the personal profile.
for (const viewport of VIEWPORTS) {
  test.describe(`profile screens, ${viewport.name}`, () => {
    const size = { width: viewport.width, height: viewport.height };
    test.use({ viewport: size });

    test('public profile, its states and the personal profile', async ({ page, browser }) => {
      test.setTimeout(90_000);
      const cook = uniqueUsername('AxeProfile');
      const name = `Axe korma ${cook}`;
      const label = (screen: string) => `${screen} (${viewport.name})`;
      await registerViaUi(page, cook);
      await page.goto('/profile');
      await expect(page.getByText('You haven’t published any recipes yet.')).toBeVisible();
      await expectAccessible(page, label('personal profile, empty'));

      const visitor = await openAnonymousPage(browser, { viewport: size });
      await visitor.goto(`/cooks/${cook}`);
      await expect(visitor.getByText(`${cook} hasn’t published any recipes yet.`)).toBeVisible();
      await expectAccessible(visitor, label('empty profile'));

      await saveRecipeViaUi(page, name, 'Veg');
      await openMyRecipeViaUi(page, name);
      await publishRecipeViaUi(page);
      await page.goto('/profile');
      await expect(page.getByRole('link', { name })).toBeVisible();
      await expectAccessible(page, label('personal profile with a recipe'));

      await visitor.reload();
      await expect(visitor.getByRole('link', { name })).toBeVisible();
      await expectAccessible(visitor, label('profile with a recipe'));
      if (viewport.name === 'mobile') {
        await visitor.setViewportSize({ width: 320, height: viewport.height });
        await expectAccessible(visitor, 'profile at 320 px');
      }

      await visitor.goto('/cooks/nobody_at_all_here');
      await expect(
        visitor.getByRole('heading', { level: 1, name: 'Profile not found' }),
      ).toBeVisible();
      await expectAccessible(visitor, label('profile not found'));
      await visitor.context().close();
    });
  });
}

// My Recipes, details, the delete dialog and Edit, including the phone bottom bar.
for (const viewport of VIEWPORTS) {
  test.describe(`recipe management screens, ${viewport.name}`, () => {
    test.use({ viewport: { width: viewport.width, height: viewport.height } });

    test('list, no results, details, delete dialog and edit', async ({ page }) => {
      test.setTimeout(60_000);
      await registerViaUi(page, uniqueUsername('AxeManage'));
      await saveRecipeViaUi(page, 'Paneer butter masala', 'Veg');
      await saveRecipeViaUi(page, 'Butter chicken', 'Non-veg');
      const label = (name: string) => `${name} (${viewport.name})`;

      await page.goto('/');
      await expect(page.getByRole('link', { name: 'Butter chicken' })).toBeVisible();
      await expectAccessible(page, label('My Recipes with results'));

      // The tab bar is at the bottom below 48 rem (768 px), the top bar above it. The bar's
      // container also holds the safe-area padding, so the nav ends at the viewport's bottom edge.
      const nav = await page.getByRole('navigation', { name: 'Main' }).boundingBox();
      if (viewport.width < 768) {
        expect((nav?.y ?? 0) + (nav?.height ?? 0)).toBeCloseTo(viewport.height, 0);
      } else {
        expect(nav?.y).toBeLessThan(10);
      }

      await page.getByLabel('Search recipes').fill('nothing like this');
      await expect(page.getByText('No recipes match your search.')).toBeVisible();
      await expectAccessible(page, label('My Recipes with no results'));
      await page.getByRole('button', { name: 'Clear search and filters' }).click();

      await page.getByRole('link', { name: 'Butter chicken' }).click();
      await expect(page.getByRole('heading', { level: 1, name: 'Butter chicken' })).toBeVisible();
      await expectAccessible(page, label('recipe details'));
      // axe reports text in its own background colour as "incomplete", not as a violation.
      await expect(page.getByRole('link', { name: 'Edit' })).toHaveCSS(
        'color',
        'rgb(255, 255, 255)',
      );

      await page.getByRole('button', { name: 'Delete', exact: true }).click();
      await expect(page.getByRole('dialog')).toBeVisible();
      await expectAccessible(page, label('delete dialog'));
      await page.keyboard.press('Escape');

      await page.getByRole('link', { name: 'Edit' }).click();
      await expect(page.getByLabel('Recipe name')).toHaveValue('Butter chicken');
      await expectAccessible(page, label('edit recipe'));
      await page.getByLabel('Recipe name').fill('');
      await page.getByRole('button', { name: 'Save changes' }).click();
      await expect(page.locator('.form-summary')).toBeVisible();
      await expectAccessible(page, label('edit recipe with errors'));
    });
  });
}

// The save control in both states, and Saved with cards and empty.
for (const viewport of VIEWPORTS) {
  test.describe(`saved recipes screens, ${viewport.name}`, () => {
    const size = { width: viewport.width, height: viewport.height };
    test.use({ viewport: size });

    test('save control and Saved', async ({ page, browser }) => {
      test.setTimeout(90_000);
      const cook = uniqueUsername('AxeCreator');
      const name = `Axe saved curry ${cook}`;
      const label = (screen: string) => `${screen} (${viewport.name})`;
      await registerViaUi(page, cook);
      await saveRecipeViaUi(page, name, 'Veg');
      const recipeUrl = await openMyRecipeViaUi(page, name);
      await publishRecipeViaUi(page);

      const saver = await openAnonymousPage(browser, { viewport: size });
      await registerViaUi(saver, uniqueUsername('AxeFan'));
      await saver.goto('/saved');
      await expect(saver.getByRole('heading', { name: 'No saved recipes yet' })).toBeVisible();
      await expectAccessible(saver, label('Saved, empty'));

      await saver.goto(recipeUrl);
      await expect(saver.getByRole('button', { name: `Save ${name}` })).toBeVisible();
      await expectAccessible(saver, label('public recipe, not saved'));
      await bookmarkRecipeViaUi(saver);
      await expectAccessible(saver, label('public recipe, saved'));

      await saver.goto('/saved');
      await expect(saver.getByRole('link', { name })).toBeVisible();
      await expectAccessible(saver, label('Saved with a recipe'));
      if (viewport.name === 'mobile') {
        // Five destinations still fit the narrowest phones.
        await saver.setViewportSize({ width: 320, height: viewport.height });
        await expectAccessible(saver, 'Saved at 320 px');
      }
      await saver.context().close();
    });
  });
}

// The photo picker (empty, attached, refused), recipe details with and without a photo,
// the remove dialog, and cards with a thumbnail.
for (const viewport of VIEWPORTS) {
  test.describe(`recipe photo screens, ${viewport.name}`, () => {
    test.use({ viewport: { width: viewport.width, height: viewport.height } });

    test('picker, details photo section, remove dialog and cards', async ({ page }) => {
      test.setTimeout(90_000);
      const label = (name: string) => `${name} (${viewport.name})`;
      const dish = path.join(path.dirname(fileURLToPath(import.meta.url)), 'fixtures', 'dish.jpg');
      await registerViaUi(page, uniqueUsername('AxePhoto'));

      await page.goto('/recipes/new');
      const pictured = recipeText('Pictured paneer');
      await page.getByLabel('Title').fill(pictured.title);
      await page.getByLabel('Ingredients').fill(pictured.ingredients);
      await page.getByLabel('Method').fill(pictured.method);
      await expect(page.getByRole('button', { name: 'Choose photo' })).toBeVisible();
      await expectAccessible(page, label('add recipe with the photo picker'));
      const input = page.locator('input[type="file"]');
      await input.setInputFiles({
        name: 'notes.pdf',
        mimeType: 'application/pdf',
        buffer: Buffer.from('%PDF-1.4'),
      });
      await expect(
        page.getByText('This file is not a supported photo.', { exact: false }),
      ).toBeVisible();
      await expectAccessible(page, label('add recipe with a refused photo'));
      await input.setInputFiles(dish);
      await expect(page.getByRole('img', { name: 'Preview of your photo' })).toBeVisible();
      await expectAccessible(page, label('add recipe with a photo attached'));
      await page.getByRole('button', { name: 'Add recipe' }).click();
      await expect(page.getByRole('link', { name: pictured.title, exact: true })).toBeVisible({
        timeout: 10_000,
      });

      await saveRecipeViaUi(page, 'Plain dal', 'Veg');
      await openMyRecipeViaUi(page, 'Plain dal');
      await expect(page.getByRole('button', { name: 'Add photo' })).toBeVisible();
      await expectAccessible(page, label('details without a photo'));

      await openMyRecipeViaUi(page, 'Pictured paneer');
      await expect(page.getByRole('img', { name: 'Photo of Pictured paneer' })).toBeVisible();
      await expectAccessible(page, label('details with a photo'));
      await page.getByRole('button', { name: 'Remove photo' }).click();
      await expect(page.getByRole('dialog', { name: 'Remove this photo?' })).toBeVisible();
      await expectAccessible(page, label('remove photo dialog'));
      await page.keyboard.press('Escape');

      await page.goto('/');
      await expect(page.getByRole('link', { name: 'Pictured paneer' })).toBeVisible();
      await expectAccessible(page, label('My Recipes with a thumbnail and a placeholder'));
    });
  });
}

// The administration screens, and what a user sees at their address.
for (const viewport of VIEWPORTS) {
  test.describe(`admin screens, ${viewport.name}`, () => {
    test.use({ viewport: { width: viewport.width, height: viewport.height } });

    test('dashboard, lists, details, retry, change password and no access', async ({
      page,
      browser,
    }) => {
      test.setTimeout(120_000);
      const label = (name: string) => `${name} (${viewport.name})`;
      const marker = uniqueUsername('AxeFail');
      const owner = await openAnonymousPage(browser, {
        viewport: { width: viewport.width, height: viewport.height },
      });
      await registerViaUi(owner, uniqueUsername('AxeOwner'));
      const stuck = recipeText(`${marker} paneer`);
      await submitRecipeViaUi(owner, {
        ...stuck,
        method: `${stuck.method}\n${uniqueOnce('provider-error')}`,
      });
      await openEntryViaUi(owner, stuck.title);
      await waitForStatusText(owner, 'The AI review failed.');
      await owner.goto('/admin');
      await expect(owner.getByText('This part of CookNote is for administrators.')).toBeVisible();
      await expectAccessible(owner, label('no access'));
      await owner.context().close();

      await loginAsAdmin(page);
      await expect(page.getByRole('link', { name: 'View failed submissions' })).toBeVisible();
      await expectAccessible(page, label('dashboard'));

      for (const status of ['PENDING_ANALYSIS', 'PROCESSING', 'FAILED']) {
        await page.goto(`/admin/submissions?status=${status}`);
        await expect(page.getByRole('navigation', { name: 'Submission status' })).toBeVisible();
        await expect(page.getByText('Loading submissions…')).toHaveCount(0);
        await expectAccessible(page, label(`list ${status}`));
      }

      await page.goto('/admin/submissions?status=FAILED');
      await page.getByRole('link', { name: new RegExp(`^${marker}`) }).click();
      await expect(page.getByRole('button', { name: 'Retry analysis' })).toBeVisible();
      await expectAccessible(page, label('failed details'));
      await page.getByRole('button', { name: 'Retry analysis' }).click();
      await expect(
        page.getByRole('heading', { level: 1, name: 'This submission no longer exists' }),
      ).toBeVisible({ timeout: 20_000 });
      await expectAccessible(page, label('details after retry'));

      await page.goto('/admin/password');
      await checkScreen(
        page,
        { path: '', primary: 'Change password', errorState: true },
        label('admin change password'),
      );
    });
  });
}

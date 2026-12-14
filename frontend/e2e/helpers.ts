import {
  type Browser,
  type BrowserContextOptions,
  expect,
  type Locator,
  type Page,
} from '@playwright/test';

export const PASSWORD = 'simmering-tomatoes-42';
export const NEW_PASSWORD = 'roasted-peppers-and-garlic';

/** A username unique to this run, so runs against the same database never collide. */
export function uniqueUsername(prefix: string): string {
  return `${prefix}_${Math.random().toString(36).slice(2, 12)}`;
}

/**
 * A line that makes the simulated provider fail once with `mode`. The marker keeps the text unlike
 * any it has seen before, because the simulator may outlive one run.
 */
export function uniqueOnce(mode: string): string {
  return `#sim:${mode}-once\nMarker ${uniqueUsername('run')}.`;
}

/** The home screen's heading: shown once a user is signed in. */
export function myRecipesHeading(page: Page) {
  return page.getByRole('heading', { level: 1, name: 'My Recipes' });
}

/** A link in the signed-in navigation (screens may repeat it in their content). */
export function navLink(
  page: Page,
  name: 'My Recipes' | 'Add Recipe' | 'Explore' | 'Saved' | 'Profile',
) {
  return page.getByRole('navigation', { name: 'Main' }).getByRole('link', { name, exact: true });
}

/** Account settings, reached the way a user does: Profile, then the link. */
export async function openAccountSettings(page: Page) {
  await navLink(page, 'Profile').click();
  await page.getByRole('link', { name: 'Account settings' }).click();
  await expect(page.getByRole('heading', { level: 1, name: 'Account settings' })).toBeVisible();
}

/** Opens a user's public profile by its address. */
export async function openProfile(page: Page, username: string) {
  await page.goto(`/cooks/${username}`);
  await expect(page.getByRole('heading', { level: 1, name: username })).toBeVisible();
}

/** Saves the other user's recipe whose page is open. */
export async function bookmarkRecipeViaUi(page: Page) {
  await page.getByRole('button', { name: /^Save / }).click();
  await expect(page.getByRole('button', { name: 'Remove from Saved', exact: true })).toBeVisible();
}

/** Registers through the Registration screen and waits for My Recipes. */
export async function registerViaUi(page: Page, username: string, password = PASSWORD) {
  await page.goto('/register');
  await page.getByLabel('Username').fill(username);
  await page.getByLabel('Password', { exact: true }).fill(password);
  await page.getByLabel('Confirm password').fill(password);
  await page.getByRole('button', { name: 'Create account' }).click();
  await expect(myRecipesHeading(page)).toBeVisible();
}

/** Logs in through the Login screen and waits for My Recipes. */
export async function loginViaUi(page: Page, username: string, password = PASSWORD) {
  await page.goto('/login');
  await page.getByLabel('Username').fill(username);
  await page.getByLabel('Password', { exact: true }).fill(password);
  await page.getByRole('button', { name: 'Log in' }).click();
  await expect(myRecipesHeading(page)).toBeVisible();
}

/**
 * Presses Tab until `target` has focus (failing after `maxTabs`), then checks the focus is
 * visible: an outline is drawn (SC-008).
 */
export async function tabTo(page: Page, target: Locator, maxTabs = 40) {
  for (let i = 0; i < maxTabs; i++) {
    await page.keyboard.press('Tab');
    if (await target.evaluate((element) => element === document.activeElement)) {
      await expectVisibleFocus(target);
      return;
    }
  }
  throw new Error(`Could not reach ${target.toString()} with Tab`);
}

export async function expectVisibleFocus(target: Locator) {
  const outline = await target.evaluate((element) => {
    const style = getComputedStyle(element);
    return { style: style.outlineStyle, width: parseFloat(style.outlineWidth) };
  });
  expect(outline.style, 'focus outline style').not.toBe('none');
  expect(outline.width, 'focus outline width').toBeGreaterThanOrEqual(2);
}

/** The FR-AI-01 example from the requirements. */
export const FR_AI_01_EXAMPLE =
  'I take two onions and three tomatoes, chop them finely. Heat some oil, add mustard seeds and ' +
  'curry leaves. Then add onions and cook until golden. Add tomatoes, turmeric, chilli powder and ' +
  'salt. Cook until soft. Add paneer and cook for five more minutes.';

/** What the user writes on Add Recipe, with an optional photo file. */
export interface RecipeText {
  title: string;
  ingredients: string;
  method: string;
  photo?: string;
}

export const FR_AI_01_INGREDIENTS = [
  'two onions',
  'three tomatoes',
  'some oil',
  'mustard seeds',
  'curry leaves',
  'turmeric',
  'chilli powder',
  'salt',
  'paneer',
].join('\n');

/** A recipe made of the FR-AI-01 example. */
export function recipeText(title: string, overrides: Partial<RecipeText> = {}): RecipeText {
  return { title, ingredients: FR_AI_01_INGREDIENTS, method: FR_AI_01_EXAMPLE, ...overrides };
}

/** Adds a recipe through the Add Recipe screen and waits to be back on My Recipes. */
export async function submitRecipeViaUi(page: Page, text: RecipeText) {
  await page.goto('/recipes/new');
  await page.getByLabel('Title').fill(text.title);
  await page.getByLabel('Ingredients').fill(text.ingredients);
  await page.getByLabel('Method').fill(text.method);
  if (text.photo !== undefined) {
    await page.locator('input[type="file"]').setInputFiles(text.photo);
  }
  await page.getByRole('button', { name: 'Add recipe' }).click();
  await expect(myRecipesHeading(page)).toBeVisible();
}

/** Adds a recipe and waits until the analysis has saved it, private, in My Recipes. */
export async function createRecipe(page: Page, text: RecipeText) {
  await submitRecipeViaUi(page, text);
  await expect(page.getByRole('link', { name: text.title, exact: true })).toBeVisible({
    timeout: 10_000,
  });
}

/** `createRecipe` with a name and the classification the analyser should give it. */
export async function saveRecipeViaUi(page: Page, name: string, classification: 'Veg' | 'Non-veg') {
  const ingredients =
    classification === 'Veg' ? FR_AI_01_INGREDIENTS : `500 g chicken\n${FR_AI_01_INGREDIENTS}`;
  await createRecipe(page, recipeText(name, { ingredients }));
}

/** Opens an unfinished recipe from the In review group on My Recipes. */
export async function openEntryViaUi(page: Page, title: string) {
  await page.goto('/');
  await page.locator('.entry-card', { hasText: title }).getByRole('link').click();
  await expect(page.getByRole('heading', { level: 1, name: title })).toBeVisible();
}

/** Opens a saved recipe from My Recipes. Returns its URL, which is also its shareable link. */
export async function openMyRecipeViaUi(page: Page, name: string) {
  await page.goto('/');
  await page.getByRole('link', { name }).click();
  await expect(page.getByRole('heading', { level: 1, name })).toBeVisible();
  return page.url();
}

/** Makes the recipe whose details screen is open public. */
export async function publishRecipeViaUi(page: Page) {
  await page.getByRole('button', { name: 'Make public' }).click();
  await expect(page.getByText('This recipe is now public.', { exact: false })).toBeVisible();
}

/** A page in a new browser context with no session: a visitor. Close it with its context. */
export async function openAnonymousPage(browser: Browser, options?: BrowserContextOptions) {
  const context = await browser.newContext(options);
  return context.newPage();
}

/** Waits until the In review screen’s live status line shows `text`. */
export async function waitForStatusText(page: Page, text: string, timeout = 10_000) {
  await expect(page.locator('main [role="status"][aria-live="polite"]')).toContainText(text, {
    timeout,
  });
}

/**
 * The administrator the admin journeys sign in as. It cannot be created by a test: see
 * specs/009-admin-area/quickstart.md.
 */
export function adminCredentials() {
  const username = process.env.COOKNOTE_E2E_ADMIN_USERNAME;
  const password = process.env.COOKNOTE_E2E_ADMIN_PASSWORD;
  if (!username || !password) {
    throw new Error(
      'Set COOKNOTE_E2E_ADMIN_USERNAME and COOKNOTE_E2E_ADMIN_PASSWORD to an existing ' +
        'administrator (specs/009-admin-area/quickstart.md).',
    );
  }
  return { username, password };
}

/** Logs in as the administrator and waits for the dashboard. */
export async function loginAsAdmin(page: Page) {
  const { username, password } = adminCredentials();
  await page.goto('/login');
  await page.getByLabel('Username').fill(username);
  await page.getByLabel('Password', { exact: true }).fill(password);
  await page.getByRole('button', { name: 'Log in' }).click();
  await expect(page.getByRole('heading', { level: 1, name: 'Dashboard' })).toBeVisible();
}

import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { type APIRequestContext, expect, type Page, test } from '@playwright/test';
import {
  bookmarkRecipeViaUi,
  navLink,
  openAnonymousPage,
  openMyRecipeViaUi,
  publishRecipeViaUi,
  recipeText,
  registerViaUi,
  saveRecipeViaUi,
  uniqueUsername,
} from './helpers';

// Feature 008: recipe photos (SC-001, SC-003, SC-005).
const FIXTURES = path.join(path.dirname(fileURLToPath(import.meta.url)), 'fixtures');
const DISH = path.join(FIXTURES, 'dish.jpg');
const DISH_ROTATED = path.join(FIXTURES, 'dish-rotated.jpg');

const PHOTO_PATH = /\/api\/v1\/photos\/[0-9a-f-]{36}\/(display|thumbnail)$/;

/** The thumbnail address shown on the recipe's card in My Recipes. */
async function thumbnailOnMyRecipes(page: Page, name: string): Promise<string> {
  await page.goto('/');
  const card = page.getByRole('listitem').filter({ hasText: name });
  const image = card.locator('img');
  await expect(image).toBeVisible();
  const src = await image.getAttribute('src');
  expect(src).toMatch(/\/thumbnail$/);
  return src ?? '';
}

/** The status of a GET of `url` for a client (anonymous when it has no session). */
async function statusOf(request: APIRequestContext, url: string): Promise<number> {
  return (await request.get(url)).status();
}

/** Makes the recipe whose details screen is open private, through the confirmation. */
async function makePrivateViaUi(page: Page) {
  await page.getByRole('button', { name: 'Make private' }).click();
  const dialog = page.getByRole('dialog', { name: 'Make this recipe private?' });
  await dialog.getByRole('button', { name: 'Make private' }).click();
  await expect(page.getByText('This recipe is now private.')).toBeVisible();
}

/** Adds or replaces the photo of the recipe whose details are open, through the file chooser. */
async function choosePhotoOnDetails(
  page: Page,
  button: 'Add photo' | 'Replace photo',
  file: string,
) {
  const chooser = page.waitForEvent('filechooser');
  await page.getByRole('button', { name: button }).click();
  await (await chooser).setFiles(file);
}

test('a recipe added with a photo shows it on details and My Recipes (US1, SC-001)', async ({
  page,
}) => {
  test.setTimeout(90_000);
  await registerViaUi(page, uniqueUsername('PhotoDraft'));
  const name = 'Photographed paneer';

  await page.goto('/recipes/new');
  const text = recipeText(name);
  const opened = Date.now();
  await page.getByLabel('Title').fill(text.title);
  await page.getByLabel('Ingredients').fill(text.ingredients);
  await page.getByLabel('Method').fill(text.method);

  // Browser checks: a wrong type and an oversize file are refused with their messages.
  const input = page.locator('input[type="file"]');
  await input.setInputFiles({
    name: 'notes.pdf',
    mimeType: 'application/pdf',
    buffer: Buffer.from('%PDF-1.4'),
  });
  await expect(
    page.getByRole('alert').filter({ hasText: 'This file is not a supported photo.' }),
  ).toBeVisible();
  await input.setInputFiles({
    name: 'huge.jpg',
    mimeType: 'image/jpeg',
    buffer: Buffer.alloc(5 * 1024 * 1024 + 1),
  });
  await expect(page.getByRole('alert').filter({ hasText: 'larger than 5 MB' })).toBeVisible();

  // SC-001: after choosing the file, two actions (choose, Add).
  const chooser = page.waitForEvent('filechooser');
  await page.getByRole('button', { name: 'Choose photo' }).click();
  await (await chooser).setFiles(DISH);
  await expect(page.getByRole('img', { name: 'Preview of your photo' })).toBeVisible();
  await page.getByRole('button', { name: 'Add recipe' }).click();
  await expect(page.getByRole('link', { name, exact: true })).toBeVisible({ timeout: 10_000 });

  await openMyRecipeViaUi(page, name);
  const photo = page.getByRole('img', { name: `Photo of ${name}` });
  await expect(photo).toBeVisible();
  expect(Date.now() - opened).toBeLessThan(30_000);
  expect(await photo.getAttribute('src')).toMatch(/\/display$/);
  await thumbnailOnMyRecipes(page, name);
});

test('the owner adds, replaces and removes a photo from recipe details (US2, SC-001)', async ({
  page,
}) => {
  test.setTimeout(90_000);
  await registerViaUi(page, uniqueUsername('PhotoManage'));
  const name = 'Managed dal';
  await saveRecipeViaUi(page, name, 'Veg');
  const opened = Date.now();
  await openMyRecipeViaUi(page, name);

  // Add: one action after choosing the file.
  await choosePhotoOnDetails(page, 'Add photo', DISH);
  const photo = page.getByRole('img', { name: `Photo of ${name}` });
  await expect(photo).toBeVisible();
  expect(Date.now() - opened).toBeLessThan(30_000);
  const first = (await photo.getAttribute('src')) ?? '';

  // Replace with a sideways phone photo: it is shown upright, at a new address.
  await choosePhotoOnDetails(page, 'Replace photo', DISH_ROTATED);
  await expect(photo).not.toHaveAttribute('src', first);
  await expect
    .poll(() =>
      photo.evaluate((image: HTMLImageElement) => image.naturalHeight > image.naturalWidth),
    )
    .toBe(true);
  expect(await statusOf(page.request, first)).toBe(404);

  // Remove: Keep photo changes nothing; Remove photo removes it.
  await page.getByRole('button', { name: 'Remove photo' }).click();
  const dialog = page.getByRole('dialog', { name: 'Remove this photo?' });
  await expect(dialog).toContainText(
    'The photo will be deleted from this recipe everywhere it appears. This cannot be undone.',
  );
  await dialog.getByRole('button', { name: 'Keep photo' }).click();
  await expect(photo).toBeVisible();
  await page.getByRole('button', { name: 'Remove photo' }).click();
  await dialog.getByRole('button', { name: 'Remove photo' }).click();
  await expect(page.getByText('Photo removed.')).toBeAttached();
  await expect(photo).toHaveCount(0);
  await expect(page.getByRole('button', { name: 'Add photo' })).toBeFocused();
});

test('a photo is as private as its recipe at every request (US4, SC-005)', async ({
  page,
  browser,
}) => {
  test.setTimeout(90_000);
  await registerViaUi(page, uniqueUsername('PhotoPrivacy'));
  const name = 'Private photo soup';
  await saveRecipeViaUi(page, name, 'Veg');
  await openMyRecipeViaUi(page, name);
  await choosePhotoOnDetails(page, 'Add photo', DISH);
  await expect(page.getByRole('img', { name: `Photo of ${name}` })).toBeVisible();
  const thumbnail = await thumbnailOnMyRecipes(page, name);
  expect(thumbnail).toMatch(PHOTO_PATH);
  const url = new URL(thumbnail, page.url()).toString();

  const visitor = await openAnonymousPage(browser);
  expect(await statusOf(visitor.request, url)).toBe(404);

  await openMyRecipeViaUi(page, name);
  await publishRecipeViaUi(page);
  expect(await statusOf(visitor.request, url)).toBe(200);

  await makePrivateViaUi(page);
  expect(await statusOf(visitor.request, url)).toBe(404);
  // The owner still sees it.
  expect(await statusOf(page.request, url)).toBe(200);
  await visitor.context().close();
});

test('Explore and Saved show thumbnails, never the display version (US3, SC-003), and deletion removes the photo (US5)', async ({
  page,
  browser,
}) => {
  test.setTimeout(120_000);
  const cook = uniqueUsername('PhotoCook');
  const name = `Shared photo curry ${cook}`;
  await registerViaUi(page, cook);
  await saveRecipeViaUi(page, name, 'Veg');
  await openMyRecipeViaUi(page, name);
  await choosePhotoOnDetails(page, 'Add photo', DISH);
  await expect(page.getByRole('img', { name: `Photo of ${name}` })).toBeVisible();
  await publishRecipeViaUi(page);

  const fan = await openAnonymousPage(browser);
  await registerViaUi(fan, uniqueUsername('PhotoFan'));
  const requested: string[] = [];
  fan.on('request', (request) => {
    requested.push(new URL(request.url()).pathname);
  });

  await fan.goto(`/explore?q=${encodeURIComponent(cook)}`);
  const exploreCard = fan.getByRole('listitem').filter({ hasText: name });
  await expect(exploreCard.locator('img')).toHaveAttribute('src', /\/thumbnail$/);
  await expect
    .poll(() =>
      exploreCard.locator('img').evaluate((image: HTMLImageElement) => image.naturalWidth),
    )
    .toBeGreaterThan(0);

  await exploreCard.getByRole('link', { name }).click();
  await expect(fan.getByRole('img', { name: `Photo of ${name}` })).toBeVisible();
  await bookmarkRecipeViaUi(fan);
  requested.length = 0;
  await navLink(fan, 'Saved').click();
  const savedCard = fan.getByRole('listitem').filter({ hasText: name });
  await expect(savedCard.locator('img')).toHaveAttribute('src', /\/thumbnail$/);
  const thumbnail = (await savedCard.locator('img').getAttribute('src')) ?? '';
  expect(requested.filter((pathname) => pathname.endsWith('/display'))).toEqual([]);

  // US5: deleting the recipe removes its photo.
  await openMyRecipeViaUi(page, name);
  await page.getByRole('button', { name: 'Delete', exact: true }).click();
  await page.getByRole('dialog').getByRole('button', { name: 'Delete recipe' }).click();
  await expect(page.getByText('Recipe deleted.')).toBeVisible();
  expect(await statusOf(fan.request, new URL(thumbnail, fan.url()).toString())).toBe(404);
  await fan.context().close();
});

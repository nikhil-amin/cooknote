import { expect, type Locator, type Page } from '@playwright/test';

export const PASSWORD = 'simmering-tomatoes-42';
export const NEW_PASSWORD = 'roasted-peppers-and-garlic';

/** A username unique to this run, so runs against the same database never collide. */
export function uniqueUsername(prefix: string): string {
  return `${prefix}_${Math.random().toString(36).slice(2, 12)}`;
}

/** Registers through the Registration screen and waits for the landing page. */
export async function registerViaUi(page: Page, username: string, password = PASSWORD) {
  await page.goto('/register');
  await page.getByLabel('Username').fill(username);
  await page.getByLabel('Password', { exact: true }).fill(password);
  await page.getByLabel('Confirm password').fill(password);
  await page.getByRole('button', { name: 'Create account' }).click();
  await expect(page.getByText(`Signed in as ${username}`)).toBeVisible();
}

/** Logs in through the Login screen and waits for the landing page. */
export async function loginViaUi(page: Page, username: string, password = PASSWORD) {
  await page.goto('/login');
  await page.getByLabel('Username').fill(username);
  await page.getByLabel('Password', { exact: true }).fill(password);
  await page.getByRole('button', { name: 'Log in' }).click();
  await expect(page.getByText(`Signed in as ${username}`)).toBeVisible();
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

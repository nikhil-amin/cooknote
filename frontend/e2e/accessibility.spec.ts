import AxeBuilder from '@axe-core/playwright';
import { expect, type Page, test } from '@playwright/test';
import { registerViaUi, uniqueUsername } from './helpers';

// SC-008 (WCAG 2.2 AA), FR-031 (no horizontal scrolling, primary action visible), FR-032 (44 px).
const VIEWPORTS = [
  { name: 'mobile', width: 390, height: 844 },
  { name: 'desktop', width: 1280, height: 800 },
];

const WCAG_TAGS = ['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa', 'wcag22aa'];

interface Screen {
  path: string;
  primary: string;
  /** Submits the form empty, to scan the screen with errors shown. */
  errorState?: boolean;
}

const ANONYMOUS: Screen[] = [
  { path: '/login', primary: 'Log in', errorState: true },
  { path: '/register', primary: 'Create account', errorState: true },
];

const SIGNED_IN: Screen[] = [
  { path: '/', primary: 'Log out' },
  { path: '/account', primary: 'Save username', errorState: true },
  { path: '/account/password', primary: 'Change password', errorState: true },
  { path: '/account/delete', primary: 'Delete my account', errorState: true },
];

async function checkScreen(page: Page, screen: Screen, label: string) {
  const primary = page.getByRole('button', { name: screen.primary });
  await expect(primary).toBeVisible();
  await expectAccessible(page, label);

  if (screen.errorState === true) {
    await primary.click();
    await expect(page.locator('.form-summary')).toBeVisible();
    await expectAccessible(page, `${label} with errors`);
  }
}

async function expectAccessible(page: Page, label: string) {
  const results = await new AxeBuilder({ page }).withTags(WCAG_TAGS).analyze();
  expect(results.violations, `axe violations on ${label}`).toEqual([]);

  const overflow = await page.evaluate(
    () => document.documentElement.scrollWidth - document.documentElement.clientWidth,
  );
  expect(overflow, `horizontal scrolling on ${label}`).toBeLessThanOrEqual(0);

  const controls = page.locator('main button:visible, main a:visible');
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

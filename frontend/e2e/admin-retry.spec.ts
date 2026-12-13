import { expect, test } from '@playwright/test';
import {
  addRecipeViaUi,
  FR_AI_01_EXAMPLE,
  loginAsAdmin,
  openAnonymousPage,
  registerViaUi,
  uniqueUsername,
  waitForStatusText,
} from './helpers';

// Journey §7.8 (009 SC-002, SC-003): an administrator finds a failed analysis from the dashboard
// and retries it; the owner then saves the recipe. Needs
// COOKNOTE_FAKE_ANALYZER_FAILURE_SIMULATION=true and an existing administrator.
test('an administrator retries a failed analysis and the owner saves it', async ({
  page,
  browser,
}) => {
  test.setTimeout(90_000);
  const marker = uniqueUsername('Stuck');
  await registerViaUi(page, uniqueUsername('Owner'));
  await addRecipeViaUi(page, `${marker} ${FR_AI_01_EXAMPLE}\n#fake:provider-error-once`);
  await waitForStatusText(page, 'We couldn’t analyse this recipe.');
  await expect(page.getByText('Retries used: 0 of 5')).toBeVisible();
  const submissionUrl = page.url();

  await page.goto('/admin');
  await expect(
    page.getByRole('heading', { level: 1, name: 'You don’t have access to this page' }),
  ).toBeVisible();

  const admin = await openAnonymousPage(browser);
  await loginAsAdmin(admin);

  // Three presses from the dashboard: the figure, the submission, Retry (SC-002 allows four).
  await admin.getByRole('link', { name: 'View failed submissions' }).click();
  await admin.getByRole('link', { name: new RegExp(`^${marker}`) }).click();
  await admin.getByRole('button', { name: 'Retry analysis' }).click();
  await expect(admin.getByText('Analysis queued again.')).toBeVisible();
  await expect(admin.getByText('The owner can now review the draft.')).toBeVisible({
    timeout: 20_000,
  });

  // An administrator has no user screens and saves nothing (FR-007).
  await admin.goto('/');
  await expect(admin).toHaveURL(/\/admin$/);
  await admin.goto('/explore');
  await expect(admin.getByRole('link', { name: 'Admin area' })).toBeVisible();
  await expect(admin.getByRole('button', { name: /^Save / })).toHaveCount(0);
  await expect(admin.getByRole('link', { name: 'Log in to save' })).toHaveCount(0);
  await admin.context().close();

  await page.goto(submissionUrl);
  await page.getByRole('link', { name: 'Review draft' }).click();
  await page.getByRole('button', { name: 'Save Recipe' }).click();
  await waitForStatusText(page, 'Recipe saved. Only you can see it.');
});

import { expect, test } from '@playwright/test';
import {
  loginAsAdmin,
  openAnonymousPage,
  openEntryViaUi,
  recipeText,
  registerViaUi,
  submitRecipeViaUi,
  uniqueUsername,
  waitForStatusText,
  uniqueOnce,
} from './helpers';

// Journey §7.8 (009 SC-002, SC-003): an administrator finds a failed analysis from the dashboard
// and retries it; the owner then has the recipe, saved and private. Needs
// the app running against the simulated provider and an existing administrator.
test('an administrator retries a failed analysis and the owner gets the recipe', async ({
  page,
  browser,
}) => {
  test.setTimeout(90_000);
  const marker = uniqueUsername('Stuck');
  await registerViaUi(page, uniqueUsername('Owner'));
  const title = `${marker} paneer`;
  const text = recipeText(title);
  await submitRecipeViaUi(page, {
    ...text,
    method: `${text.method}\n${uniqueOnce('provider-error')}`,
  });
  await openEntryViaUi(page, title);
  await waitForStatusText(page, 'The AI review failed.');
  await expect(page.getByText('Retries used: 0 of 5')).toBeVisible();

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
  // Once analysed the entry is finished, so it is no longer an administrator's business.
  await expect(
    admin.getByRole('heading', { level: 1, name: 'This submission no longer exists' }),
  ).toBeVisible({ timeout: 20_000 });

  // An administrator has no user screens and saves nothing (FR-007).
  await admin.goto('/');
  await expect(admin).toHaveURL(/\/admin$/);
  await admin.goto('/explore');
  await expect(admin.getByRole('link', { name: 'Admin area' })).toBeVisible();
  await expect(admin.getByRole('button', { name: /^Save / })).toHaveCount(0);
  await expect(admin.getByRole('link', { name: 'Log in to save' })).toHaveCount(0);
  await admin.context().close();

  await page.goto('/');
  await expect(page.getByRole('link', { name: title, exact: true })).toBeVisible();
  await expect(page.getByRole('button', { name: `Private: ${title}` })).toBeVisible();
});

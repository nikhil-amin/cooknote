import { expect, test } from '@playwright/test';
import {
  openEntryViaUi,
  recipeText,
  registerViaUi,
  submitRecipeViaUi,
  uniqueUsername,
  waitForStatusText,
} from './helpers';

// Journey §7.7 (010 US3): a failed analysis keeps everything written, and the owner retries after
// the cooldown (SC-005). Needs COOKNOTE_FAKE_ANALYZER_FAILURE_SIMULATION=true on the backend; waits
// out the real 60 s cooldown.
test('a failed analysis keeps the recipe and can be retried after the cooldown', async ({
  page,
}) => {
  test.setTimeout(150_000);
  await registerViaUi(page, uniqueUsername('Retry'));
  const base = recipeText('Stubborn paneer');
  const text = { ...base, method: `${base.method}\n#fake:provider-error-once` };

  await submitRecipeViaUi(page, text);
  await expect(page.locator('.entry-card', { hasText: text.title })).toContainText(
    'Needs attention',
    { timeout: 10_000 },
  );
  await openEntryViaUi(page, text.title);
  await waitForStatusText(page, 'The AI review failed.');
  await expect(
    page.getByText('The analyser was unavailable.'),
    'the backend must run with COOKNOTE_FAKE_ANALYZER_FAILURE_SIMULATION=true',
  ).toBeVisible();

  await expect(page.getByLabel('Ingredients')).toHaveValue(text.ingredients);
  await expect(page.getByLabel('Method')).toHaveValue(text.method);
  await expect(page.getByText('Retries used: 0 of 5')).toBeVisible();
  await expect(page.getByText(/^You can retry in \d+ s$/)).toBeVisible();
  const retry = page.getByRole('button', { name: 'Retry', exact: true });
  await expect(retry).toBeDisabled();

  await expect(retry).toBeEnabled({ timeout: 75_000 });
  await retry.click();

  // The page follows the analysis to the saved recipe.
  await expect(page).toHaveURL(/\/recipes\/[0-9a-f-]{36}$/, { timeout: 15_000 });
  await expect(page.getByRole('heading', { level: 1, name: text.title })).toBeVisible();
});

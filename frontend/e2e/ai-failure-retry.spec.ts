import { expect, test } from '@playwright/test';
import {
  addRecipeViaUi,
  FR_AI_01_EXAMPLE,
  registerViaUi,
  uniqueUsername,
  waitForStatusText,
} from './helpers';

// Journey §7.7 (spec US2): a failed analysis keeps the text, and the owner retries after the
// cooldown (SC-005). Needs COOKNOTE_FAKE_ANALYZER_FAILURE_SIMULATION=true on the backend; waits
// out the real 60 s cooldown.
test('a failed analysis keeps the text and can be retried after the cooldown', async ({ page }) => {
  test.setTimeout(150_000);
  await registerViaUi(page, uniqueUsername('Retry'));
  const text = `${FR_AI_01_EXAMPLE}\n#fake:provider-error-once`;

  await addRecipeViaUi(page, text);
  await waitForStatusText(page, 'We couldn’t analyse this recipe.');
  await expect(
    page.getByText('The analyser was unavailable.'),
    'the backend must run with COOKNOTE_FAKE_ANALYZER_FAILURE_SIMULATION=true',
  ).toBeVisible();

  const original = page.getByRole('region', { name: 'Your original text' });
  await expect(original.locator('pre')).toHaveText(text);
  await expect(page.getByRole('button', { name: 'Copy text' })).toBeVisible();
  await expect(page.getByText('Retries used: 0 of 5')).toBeVisible();
  await expect(page.getByText(/^You can retry in \d+ s$/)).toBeVisible();
  const retry = page.getByRole('button', { name: 'Retry Analysis' });
  await expect(retry).toBeDisabled();

  await expect(retry).toBeEnabled({ timeout: 75_000 });
  await retry.click();

  const review = page.getByRole('link', { name: 'Review draft' });
  await expect(review).toBeVisible({ timeout: 15_000 });
  await review.click();
  await page.getByRole('button', { name: 'Save Recipe' }).click();
  await waitForStatusText(page, 'Recipe saved. Only you can see it.');
});

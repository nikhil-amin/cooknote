import { expect, test } from '@playwright/test';

test('status page reports a healthy backend and database', async ({ page }) => {
  await page.goto('/');

  await expect(page.getByRole('heading', { name: 'CookNote' })).toBeVisible();
  await expect(page.getByText('Backend: running')).toBeVisible();
  await expect(page.getByText('Database: connected')).toBeVisible();
});

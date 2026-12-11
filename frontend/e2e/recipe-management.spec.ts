import { expect, type Page, test } from '@playwright/test';
import { registerViaUi, saveRecipeViaUi, uniqueUsername } from './helpers';

/** The value shown for a term of the facts list. */
function fact(page: Page, term: string) {
  return page.locator('dt', { hasText: term }).locator('xpath=following-sibling::dd');
}

// Spec 004 end to end: add a recipe through AI, find it, edit it, delete it (SC-001, SC-008).
test('add recipes, find one, edit it, see the conflict, and delete it', async ({
  page,
  context,
}) => {
  test.setTimeout(90_000);
  await registerViaUi(page, uniqueUsername('Manage'));
  await expect(page.getByText('You haven’t saved any recipes yet.')).toBeVisible();

  const submissionUrl = await saveRecipeViaUi(page, 'Butter chicken', 'Non-veg');
  await saveRecipeViaUi(page, 'Paneer butter masala', 'Veg');
  await saveRecipeViaUi(page, 'Dal tadka', 'Veg');

  // SC-001: find a recipe by part of its name and open it in under 15 s.
  const start = Date.now();
  await page
    .getByRole('navigation', { name: 'Main' })
    .getByRole('link', { name: 'My Recipes' })
    .click();
  await page.getByLabel('Search recipes').fill('CHICK');
  await expect(page.getByText('1 recipe shown')).toBeAttached();
  await page.getByRole('link', { name: 'Butter chicken' }).click();
  await expect(page.getByRole('heading', { level: 1, name: 'Butter chicken' })).toBeVisible();
  expect(Date.now() - start).toBeLessThan(15_000);
  const recipeUrl = page.url();

  // Search, filter and sort combine, and come back after the details.
  await page.getByRole('link', { name: 'Back to My Recipes' }).click();
  await expect(page).toHaveURL(/\?q=CHICK$/);
  await page.getByLabel('Search recipes').fill('butter');
  await expect(page.getByText('2 recipes shown')).toBeAttached();
  // click, not check: the radio follows the URL, which React Router updates in a transition.
  const veg = page.getByRole('radio', { name: 'Veg', exact: true });
  await veg.click();
  await expect(veg).toBeChecked();
  await expect(page.getByText('1 recipe shown')).toBeAttached();
  await expect(page.getByRole('link', { name: 'Paneer butter masala' })).toBeVisible();
  const all = page.getByRole('radio', { name: 'All' });
  await all.click();
  await expect(all).toBeChecked();
  await page.getByLabel('Sort by').selectOption('Name A–Z');
  await expect(page.locator('.recipe-card h2')).toHaveText([
    'Butter chicken',
    'Paneer butter masala',
  ]);
  await page.getByRole('link', { name: 'Paneer butter masala' }).click();
  await page.goBack();
  await expect(page.getByLabel('Search recipes')).toHaveValue('butter');
  await expect(page.getByLabel('Sort by')).toHaveValue('name');

  // Edit the name and the times.
  await page.goto(recipeUrl);
  await page.getByRole('link', { name: 'Edit' }).click();
  await page.getByLabel('Recipe name').fill('Butter chicken masala');
  await page.getByLabel('Preparation minutes').fill('10');
  await page.getByLabel('Cooking minutes').fill('20');
  await page.getByRole('button', { name: 'Save changes' }).click();
  await expect(page.getByText('Changes saved.')).toBeVisible();
  await expect(
    page.getByRole('heading', { level: 1, name: 'Butter chicken masala' }),
  ).toBeVisible();
  await expect(fact(page, 'Total time')).toHaveText('30 minutes');

  // A second tab saving from an older version gets the conflict notice.
  await page.getByRole('link', { name: 'Edit' }).click();
  await expect(page.getByLabel('Recipe name')).toHaveValue('Butter chicken masala');
  const secondTab = await context.newPage();
  await secondTab.goto(`${recipeUrl}/edit`);
  await expect(secondTab.getByLabel('Recipe name')).toHaveValue('Butter chicken masala');
  await page.getByLabel('Servings').fill('Serves 4');
  await page.getByRole('button', { name: 'Save changes' }).click();
  await expect(page.getByText('Changes saved.')).toBeVisible();
  await secondTab.getByLabel('Servings').fill('Serves 2');
  await secondTab.getByRole('button', { name: 'Save changes' }).click();
  await expect(secondTab.getByText('This recipe was changed somewhere else.')).toBeVisible();
  await expect(secondTab.getByLabel('Servings')).toHaveValue('Serves 2');
  await secondTab.getByRole('button', { name: 'Reload latest version' }).click();
  await expect(secondTab.getByLabel('Servings')).toHaveValue('Serves 4');
  await secondTab.close();

  // Cancel keeps the recipe; confirming deletes it.
  const remove = page.getByRole('button', { name: 'Delete', exact: true });
  await remove.click();
  const dialog = page.getByRole('dialog', { name: 'Delete this recipe?' });
  await expect(dialog).toBeVisible();
  await dialog.getByRole('button', { name: 'Cancel' }).click();
  await expect(dialog).toBeHidden();
  await expect(remove).toBeFocused();
  await remove.click();
  await dialog.getByRole('button', { name: 'Delete recipe' }).click();

  await expect(page.getByText('Recipe deleted.')).toBeVisible();
  await expect(page.getByRole('link', { name: 'Dal tadka' })).toBeVisible();
  await expect(page.getByRole('link', { name: /Butter chicken/ })).toHaveCount(0);

  // SC-008: the old links show not-found.
  await page.goto(recipeUrl);
  await expect(page.getByRole('heading', { level: 1, name: 'Recipe not available' })).toBeVisible();
  await page.goto(submissionUrl);
  await expect(page.getByText('This submission could not be found.')).toBeVisible();
});

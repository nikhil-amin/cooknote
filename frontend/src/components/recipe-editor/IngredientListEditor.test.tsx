import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { useState } from 'react';
import { describe, expect, it } from 'vitest';
import { IngredientListEditor, type IngredientRow, ingredientRow } from './IngredientListEditor';

function Harness({ errors = {} }: { errors?: Partial<Record<string, string>> }) {
  const [rows, setRows] = useState<IngredientRow[]>(() => [
    ingredientRow('onions', 'two'),
    ingredientRow('paneer', '200', 'g'),
    ingredientRow('salt'),
  ]);
  const [announcement, setAnnouncement] = useState('');
  return (
    <>
      <IngredientListEditor
        rows={rows}
        onChange={setRows}
        errors={errors}
        onAnnounce={setAnnouncement}
      />
      <p role="status">{announcement}</p>
      <div data-testid="names">{rows.map((row) => row.name).join(',')}</div>
    </>
  );
}

const names = () => screen.getByTestId('names').textContent;

describe('IngredientListEditor', () => {
  it('shows one row per ingredient with Name, Quantity and Unit', () => {
    render(<Harness />);

    const first = screen.getByRole('group', { name: 'Ingredient 1' });
    expect(within(first).getByLabelText('Name')).toHaveValue('onions');
    expect(within(first).getByLabelText('Quantity')).toHaveValue('two');
    expect(within(first).getByLabelText('Unit')).toHaveValue('');
  });

  it('moves a row down, keeps focus on its button and announces the new position', async () => {
    const user = userEvent.setup();
    render(<Harness />);

    await user.click(screen.getByRole('button', { name: 'Move down onions' }));

    expect(names()).toBe('paneer,onions,salt');
    expect(screen.getByRole('button', { name: 'Move down onions' })).toHaveFocus();
    expect(screen.getByRole('status')).toHaveTextContent('Onions moved to position 2.');
  });

  it('moves a row up to the top and keeps focus on its (now inactive) Move up button', async () => {
    const user = userEvent.setup();
    render(<Harness />);

    await user.click(screen.getByRole('button', { name: 'Move up paneer' }));

    expect(names()).toBe('paneer,onions,salt');
    const button = screen.getByRole('button', { name: 'Move up paneer' });
    expect(button).toHaveFocus();
    expect(button).toHaveAttribute('aria-disabled', 'true');
    await user.click(button);
    expect(names()).toBe('paneer,onions,salt');
  });

  it('removes a row and moves focus to the next row, or to Add ingredient after the last', async () => {
    const user = userEvent.setup();
    render(<Harness />);

    await user.click(screen.getByRole('button', { name: 'Remove onions' }));
    expect(names()).toBe('paneer,salt');
    expect(screen.getByRole('button', { name: 'Remove paneer' })).toHaveFocus();
    expect(screen.getByRole('status')).toHaveTextContent('Onions removed.');

    await user.click(screen.getByRole('button', { name: 'Remove salt' }));
    expect(screen.getByRole('button', { name: 'Add ingredient' })).toHaveFocus();
  });

  it('adds an empty row and focuses its name', async () => {
    const user = userEvent.setup();
    render(<Harness />);

    await user.click(screen.getByRole('button', { name: 'Add ingredient' }));

    const added = screen.getByRole('group', { name: 'Ingredient 4' });
    expect(within(added).getByLabelText('Name')).toHaveFocus();
    expect(screen.getByRole('button', { name: 'Remove ingredient 4' })).toBeInTheDocument();
    expect(screen.getByRole('status')).toHaveTextContent('Ingredient added.');
  });

  it('shows a path error on the right row field', () => {
    render(<Harness errors={{ 'ingredients-1-name': 'Enter the ingredient name.' }} />);

    const second = screen.getByRole('group', { name: 'Ingredient 2' });
    expect(within(second).getByLabelText('Name')).toHaveAttribute('aria-invalid', 'true');
    expect(within(second).getByLabelText('Name')).toHaveAccessibleDescription(
      'Enter the ingredient name.',
    );
  });
});

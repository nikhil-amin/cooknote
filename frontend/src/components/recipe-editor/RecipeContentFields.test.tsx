import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { useState } from 'react';
import { describe, expect, it } from 'vitest';
import { RecipeContentFields } from './RecipeContentFields';
import { MINUTES_HINT, toFormValues } from './recipeForm';

function Harness({ errors = {} }: { errors?: Partial<Record<string, string>> }) {
  const [values, setValues] = useState(() =>
    toFormValues({
      name: 'Dal',
      classification: 'VEG',
      ingredients: [{ name: 'dal', quantity: null, unit: null }],
      steps: ['Boil.'],
      prepMinutes: 5,
      cookMinutes: null,
      servings: null,
    }),
  );
  const [announcement, setAnnouncement] = useState('');
  return (
    <>
      <RecipeContentFields
        values={values}
        onChange={(change) => {
          setValues((current) => ({ ...current, ...change }));
        }}
        errors={errors}
        announcement={announcement}
        onAnnounce={setAnnouncement}
      />
      <output data-testid="values">{JSON.stringify(values)}</output>
    </>
  );
}

const values = () => screen.getByTestId('values').textContent;

describe('RecipeContentFields', () => {
  it('writes every field back', async () => {
    const user = userEvent.setup();
    render(<Harness />);

    await user.type(screen.getByLabelText('Recipe name'), ' tadka');
    await user.click(screen.getByRole('radio', { name: 'Non-veg' }));
    await user.type(screen.getByLabelText('Cooking minutes'), '20');
    await user.type(screen.getByLabelText('Servings'), 'Two');

    expect(values()).toContain('"name":"Dal tadka"');
    expect(values()).toContain('"classification":"NON_VEG"');
    expect(values()).toContain('"cookMinutes":"20"');
    expect(values()).toContain('"servings":"Two"');
    expect(screen.getByLabelText('Preparation minutes')).toHaveAccessibleDescription(MINUTES_HINT);
  });

  it('announces list changes', async () => {
    const user = userEvent.setup();
    render(<Harness />);

    await user.click(screen.getByRole('button', { name: 'Add step' }));

    expect(screen.getByText('Step added.')).toHaveAttribute('role', 'status');
  });

  it('shows errors on their fields', () => {
    render(<Harness errors={{ name: 'Name needed.', classification: 'Choose one.' }} />);

    expect(screen.getByLabelText('Recipe name')).toHaveAccessibleDescription('Name needed.');
    expect(screen.getByRole('group', { name: 'Classification' })).toHaveAccessibleDescription(
      expect.stringContaining('Choose one.') as string,
    );
  });
});

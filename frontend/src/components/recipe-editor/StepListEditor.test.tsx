import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { useState } from 'react';
import { describe, expect, it } from 'vitest';
import { StepListEditor, type TextRow, textRow } from './StepListEditor';

function Harness({ errors = {} }: { errors?: Partial<Record<string, string>> }) {
  const [rows, setRows] = useState<TextRow[]>(() => [
    textRow('step', 'Chop.'),
    textRow('step', 'Fry.'),
    textRow('step', 'Serve.'),
  ]);
  const [announcement, setAnnouncement] = useState('');
  return (
    <>
      <StepListEditor rows={rows} onChange={setRows} errors={errors} onAnnounce={setAnnouncement} />
      <p role="status">{announcement}</p>
    </>
  );
}

describe('StepListEditor', () => {
  it('numbers the steps in a list', () => {
    render(<Harness />);

    expect(screen.getAllByRole('listitem')).toHaveLength(3);
    expect(screen.getByLabelText('Step 1')).toHaveValue('Chop.');
    expect(screen.getByLabelText('Step 3')).toHaveValue('Serve.');
  });

  it('moves a step up and announces it', async () => {
    const user = userEvent.setup();
    render(<Harness />);

    await user.click(screen.getByRole('button', { name: 'Move up step 3' }));

    expect(screen.getByLabelText('Step 2')).toHaveValue('Serve.');
    expect(screen.getByLabelText('Step 3')).toHaveValue('Fry.');
    expect(screen.getByRole('button', { name: 'Move up step 2' })).toHaveFocus();
    expect(screen.getByRole('status')).toHaveTextContent('Step 3 moved to position 2.');
  });

  it('removes a step and focuses the next one', async () => {
    const user = userEvent.setup();
    render(<Harness />);

    await user.click(screen.getByRole('button', { name: 'Remove step 1' }));

    expect(screen.getByLabelText('Step 1')).toHaveValue('Fry.');
    expect(screen.getByRole('button', { name: 'Remove step 1' })).toHaveFocus();
    expect(screen.getByRole('status')).toHaveTextContent('Step 1 removed.');
  });

  it('adds a step and focuses it', async () => {
    const user = userEvent.setup();
    render(<Harness />);

    await user.click(screen.getByRole('button', { name: 'Add step' }));

    expect(screen.getByLabelText('Step 4')).toHaveFocus();
  });

  it('shows a path error on its step', () => {
    render(<Harness errors={{ 'steps-1': 'Enter the step.' }} />);

    expect(screen.getByLabelText('Step 2')).toHaveAttribute('aria-invalid', 'true');
  });
});

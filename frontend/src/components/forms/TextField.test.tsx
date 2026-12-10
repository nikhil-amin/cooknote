import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { useState } from 'react';
import { describe, expect, it } from 'vitest';
import { TextField } from './TextField';

function Harness({ hint, error }: { hint?: string; error?: string }) {
  const [value, setValue] = useState('');
  return (
    <TextField
      id="username"
      label="Username"
      value={value}
      onChange={setValue}
      hint={hint}
      error={error}
    />
  );
}

describe('TextField', () => {
  it('has a visible label and reports typed values', async () => {
    const user = userEvent.setup();
    render(<Harness />);

    const input = screen.getByLabelText('Username');
    await user.type(input, 'Cook_Book');

    expect(input).toHaveValue('Cook_Book');
    expect(input).not.toHaveAttribute('aria-invalid');
    expect(input).not.toHaveAttribute('aria-describedby');
  });

  it('describes the input with its hint', () => {
    render(<Harness hint="3 to 30 letters, digits or underscores" />);

    expect(screen.getByLabelText('Username')).toHaveAccessibleDescription(
      '3 to 30 letters, digits or underscores',
    );
  });

  it('marks the input invalid and links the error', () => {
    render(<Harness hint="Hint" error="This username is not available." />);
    const input = screen.getByLabelText('Username');

    expect(input).toHaveAttribute('aria-invalid', 'true');
    expect(input).toHaveAccessibleDescription('Hint This username is not available.');
    expect(screen.getByText('This username is not available.')).toBeVisible();
  });
});

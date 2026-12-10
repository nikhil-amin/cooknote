import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { useState } from 'react';
import { describe, expect, it } from 'vitest';
import { PasswordField } from './PasswordField';

function Harness({ error }: { error?: string }) {
  const [value, setValue] = useState('');
  return (
    <PasswordField
      id="password"
      label="Password"
      value={value}
      onChange={setValue}
      hint="At least 8 characters"
      error={error}
      autoComplete="new-password"
    />
  );
}

describe('PasswordField', () => {
  it('is hidden by default', () => {
    render(<Harness />);

    expect(screen.getByLabelText('Password')).toHaveAttribute('type', 'password');
    expect(screen.getByRole('button', { name: 'Show password' })).toHaveAttribute(
      'aria-pressed',
      'false',
    );
  });

  it('toggles visibility and keeps the value', async () => {
    const user = userEvent.setup();
    render(<Harness />);
    const input = screen.getByLabelText('Password');
    await user.type(input, 'secret pass');

    await user.click(screen.getByRole('button', { name: 'Show password' }));

    expect(input).toHaveAttribute('type', 'text');
    expect(input).toHaveValue('secret pass');
    expect(screen.getByRole('button', { name: 'Hide password' })).toHaveAttribute(
      'aria-pressed',
      'true',
    );

    await user.click(screen.getByRole('button', { name: 'Hide password' }));

    expect(input).toHaveAttribute('type', 'password');
    expect(input).toHaveValue('secret pass');
  });

  it('links the hint and error to the input', () => {
    render(<Harness error="Use at least 8 characters." />);
    const input = screen.getByLabelText('Password');

    expect(input).toHaveAttribute('aria-invalid', 'true');
    expect(input).toHaveAccessibleDescription('At least 8 characters Use at least 8 characters.');
  });

  it('uses a toggle with a 44 px minimum target class', () => {
    render(<Harness />);

    expect(screen.getByRole('button', { name: 'Show password' })).toHaveClass('field__toggle');
  });
});

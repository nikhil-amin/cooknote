import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { useState } from 'react';
import { describe, expect, it } from 'vitest';
import { codePointLength, TextAreaField } from './TextAreaField';

function Harness({
  initial = '',
  hint,
  error,
  maxLength,
}: {
  initial?: string;
  hint?: string;
  error?: string;
  maxLength?: number;
}) {
  const [value, setValue] = useState(initial);
  return (
    <TextAreaField
      id="text"
      label="Recipe description"
      value={value}
      onChange={setValue}
      hint={hint}
      error={error}
      maxLength={maxLength}
    />
  );
}

describe('TextAreaField', () => {
  it('has a visible label and reports typed values', async () => {
    const user = userEvent.setup();
    render(<Harness />);

    const textarea = screen.getByLabelText('Recipe description');
    await user.type(textarea, 'Two onions{Enter}Fry them');

    expect(textarea.tagName).toBe('TEXTAREA');
    expect(textarea).toHaveValue('Two onions\nFry them');
    expect(textarea).not.toHaveAttribute('aria-invalid');
  });

  it('links the hint and the error', () => {
    render(<Harness hint="In your own words." error="Enter a recipe description." />);
    const textarea = screen.getByLabelText('Recipe description');

    expect(textarea).toHaveAttribute('aria-invalid', 'true');
    expect(textarea).toHaveAccessibleDescription('In your own words. Enter a recipe description.');
  });

  it('counts code points and announces only near the limit', () => {
    const { unmount } = render(<Harness initial="ab😀" maxLength={100} />);
    const count = screen.getByText('3 / 100');
    expect(count).toHaveAttribute('aria-live', 'off');
    unmount();

    render(<Harness initial={'x'.repeat(9_000)} maxLength={10_000} />);
    expect(screen.getByText('9,000 / 10,000')).toHaveAttribute('aria-live', 'polite');
  });

  it('counts an emoji as one character', () => {
    expect(codePointLength('😀')).toBe(1);
    expect(codePointLength('é')).toBe(2);
  });
});

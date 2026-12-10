import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import { FormErrorSummary } from './FormErrorSummary';

describe('FormErrorSummary', () => {
  it('renders nothing without problems', () => {
    const { container } = render(<FormErrorSummary errors={[]} attempt={0} />);

    expect(container).toBeEmptyDOMElement();
  });

  it('focuses itself and links each error to its field', async () => {
    const user = userEvent.setup();
    render(
      <>
        <input id="username" aria-label="Username" />
        <FormErrorSummary
          errors={[{ fieldId: 'username', message: 'Use 3 to 30 letters, digits or underscores.' }]}
          attempt={1}
        />
      </>,
    );

    const summary = screen.getByRole('heading', {
      name: 'Please check the following',
    }).parentElement;
    expect(summary).toHaveFocus();
    expect(summary).not.toHaveAttribute('role', 'alert');

    await user.click(
      screen.getByRole('link', { name: 'Use 3 to 30 letters, digits or underscores.' }),
    );

    expect(screen.getByLabelText('Username')).toHaveFocus();
  });

  it('shows a form-level message', () => {
    render(
      <FormErrorSummary errors={[]} message="The username or password is incorrect." attempt={1} />,
    );

    expect(screen.getByText('The username or password is incorrect.')).toBeVisible();
  });

  it('takes focus again on a new attempt', () => {
    const errors = [{ fieldId: 'password', message: 'Too short.' }];
    const { rerender } = render(
      <>
        <button type="button">Other</button>
        <FormErrorSummary errors={errors} attempt={1} />
      </>,
    );
    screen.getByRole('button', { name: 'Other' }).focus();

    rerender(
      <>
        <button type="button">Other</button>
        <FormErrorSummary errors={errors} attempt={2} />
      </>,
    );

    expect(
      screen.getByRole('heading', { name: 'Please check the following' }).parentElement,
    ).toHaveFocus();
  });
});

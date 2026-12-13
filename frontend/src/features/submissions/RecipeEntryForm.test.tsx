import { fireEvent, render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { useState } from 'react';
import { describe, expect, it, vi } from 'vitest';
import {
  ENTRY_MESSAGES,
  INGREDIENTS_HINT,
  METHOD_HINT,
  RecipeEntryForm,
  type RecipeEntryFormProps,
} from './RecipeEntryForm';
import type { RecipeEntry, SubmissionFailure } from './submissionsApi';
import { ENTRY } from './testData';

const EMPTY: RecipeEntry = { title: '', ingredients: '', method: '' };

function Form({
  initial = EMPTY,
  ...props
}: { initial?: RecipeEntry } & Partial<RecipeEntryFormProps>) {
  const [entry, setEntry] = useState(initial);
  return (
    <RecipeEntryForm
      photo={null}
      onPhotoChange={() => undefined}
      onSubmit={() => Promise.resolve(null)}
      submitLabel="Add recipe"
      busyLabel="Adding…"
      {...props}
      entry={entry}
      onChange={setEntry}
    />
  );
}

const submitButton = () => screen.getByRole('button', { name: 'Add recipe' });

describe('RecipeEntryForm', () => {
  it('labels three required fields, with hints and counters, and a photo', () => {
    render(<Form />);

    expect(screen.getByLabelText('Title')).toBeRequired();
    expect(screen.getByLabelText('Ingredients')).toBeRequired();
    expect(screen.getByLabelText('Method')).toBeRequired();
    expect(screen.getByLabelText('Ingredients')).toHaveAccessibleDescription(INGREDIENTS_HINT);
    expect(screen.getByLabelText('Method')).toHaveAccessibleDescription(METHOD_HINT);
    expect(screen.getByText('0 / 5,000')).toBeInTheDocument();
    expect(screen.getByText('0 / 10,000')).toBeInTheDocument();
    expect(screen.getByRole('group', { name: /photo/i })).toBeInTheDocument();
  });

  it('names every missing field without sending', async () => {
    const user = userEvent.setup();
    const onSubmit = vi.fn();
    render(<Form onSubmit={onSubmit} />);

    await user.type(screen.getByLabelText('Method'), '   ');
    await user.click(submitButton());

    for (const [label, field] of [
      ['Title', 'title'],
      ['Ingredients', 'ingredients'],
      ['Method', 'method'],
    ] as const) {
      expect(screen.getByLabelText(label)).toHaveAccessibleDescription(
        expect.stringContaining(ENTRY_MESSAGES[field].required),
      );
    }
    expect(onSubmit).not.toHaveBeenCalled();
  });

  // 011 (FR-009): each error sits with its field, linked to it, and focus goes to the summary.
  it('links each error to its field, below it, and moves focus to the summary', async () => {
    const user = userEvent.setup();
    const { container } = render(<Form />);

    await user.click(submitButton());

    for (const id of ['title', 'ingredients', 'method']) {
      const field = container.querySelector(`#${id}`) as HTMLElement;
      const error = container.querySelector(`#${id}-error`) as HTMLElement;
      expect(error).not.toBeNull();
      expect(field.getAttribute('aria-describedby')?.split(' ')).toContain(`${id}-error`);
      expect(field.compareDocumentPosition(error) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
    }
    expect(container.querySelector('.form-summary')).toHaveFocus();
  });

  it('refuses a text over its limit without sending', async () => {
    const user = userEvent.setup();
    const onSubmit = vi.fn();
    render(<Form initial={ENTRY} onSubmit={onSubmit} />);

    fireEvent.change(screen.getByLabelText('Ingredients'), {
      target: { value: 'x'.repeat(5_001) },
    });
    await user.click(submitButton());

    expect(screen.getByLabelText('Ingredients')).toHaveAttribute('aria-invalid', 'true');
    expect(screen.getAllByText(ENTRY_MESSAGES.ingredients.tooLong).length).toBeGreaterThan(0);
    expect(onSubmit).not.toHaveBeenCalled();
  });

  it('shows a photo refusal next to the picker and keeps the texts', async () => {
    const user = userEvent.setup();
    const refusal: SubmissionFailure = {
      code: 'PHOTO_TOO_LARGE',
      message: 'That photo is too large.',
      fieldErrors: {},
      transient: false,
    };
    render(<Form initial={ENTRY} onSubmit={() => Promise.resolve(refusal)} />);

    await user.click(submitButton());

    expect((await screen.findAllByText('That photo is too large.')).length).toBeGreaterThan(0);
    expect(screen.getByLabelText('Title')).toHaveValue(ENTRY.title);
    expect(screen.getByLabelText('Method')).toHaveValue(ENTRY.method);
  });

  it('moves focus to the summary of the server’s field errors', async () => {
    const user = userEvent.setup();
    const refusal: SubmissionFailure = {
      code: 'VALIDATION_FAILED',
      fieldErrors: { title: 'That title cannot be used.' },
      transient: false,
    };
    const { container } = render(
      <Form initial={ENTRY} onSubmit={() => Promise.resolve(refusal)} />,
    );

    await user.click(submitButton());

    expect(screen.getByLabelText('Title')).toHaveAttribute('aria-invalid', 'true');
    expect(container.querySelector('.form-summary')).toHaveFocus();
  });

  it('cannot be typed into or sent when read-only', () => {
    render(<Form initial={ENTRY} readOnly />);

    expect(screen.getByLabelText('Title')).toHaveAttribute('readonly');
    expect(screen.getByLabelText('Ingredients')).toHaveAttribute('readonly');
    expect(screen.getByLabelText('Method')).toHaveAttribute('readonly');
    expect(screen.queryByRole('button', { name: 'Add recipe' })).not.toBeInTheDocument();
    expect(screen.queryByRole('group', { name: /photo/i })).not.toBeInTheDocument();
  });
});

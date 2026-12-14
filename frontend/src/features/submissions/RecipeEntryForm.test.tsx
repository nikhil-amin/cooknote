import { act, fireEvent, render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { useState } from 'react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { getJson } from '../../api/client';
import {
  ENTRY_MESSAGES,
  INGREDIENTS_HINT,
  METHOD_HINT,
  RecipeEntryForm,
  type RecipeEntryFormProps,
} from './RecipeEntryForm';
import type { RecipeEntry, SubmissionFailure } from './submissionsApi';
import { ENTRY, okResult } from './testData';

vi.mock('../../api/client', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../../api/client')>();
  return { ...actual, getJson: vi.fn() };
});

const mockedGet = vi.mocked(getJson);

const settings = (aiProvider: string | null = null, aiLocal = false) =>
  okResult({ maxEntryCharacters: 12_000, aiConfigured: true, aiProvider, aiLocal });

const NOTICE =
  'Your title, ingredients and method are sent to Anthropic, an AI provider, to turn them into' +
  ' a recipe. Your photo and account details are not sent.';

const LOCAL_NOTICE =
  'Your title, ingredients and method are analysed by an AI model on this server and are not sent' +
  ' to an outside service. Your photo and account details are not used.';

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
  beforeEach(() => {
    mockedGet.mockResolvedValue(settings());
  });
  afterEach(() => {
    mockedGet.mockReset();
  });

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

  // 012 (FR-008): users are told where their text goes, only when a live AI provider is used.
  it('tells the user their text goes to Anthropic, above the submit button', async () => {
    mockedGet.mockResolvedValue(settings('Anthropic'));
    render(<Form />);

    const notice = await screen.findByText(NOTICE);
    expect(notice.tagName).toBe('P');
    expect(notice.compareDocumentPosition(submitButton())).toBe(Node.DOCUMENT_POSITION_FOLLOWING);
    expect(mockedGet).toHaveBeenCalledWith('/api/v1/submissions/settings');
    expect(mockedGet).toHaveBeenCalledTimes(1);
  });

  // 013 (FR-009): the notice names whichever provider is configured, or says the text stays.
  it('names the configured provider, as plain text', async () => {
    mockedGet.mockResolvedValue(settings('<b>Groq</b>'));
    render(<Form />);

    expect(await screen.findByText(/are sent to <b>Groq<\/b>, an AI provider/)).toBeInTheDocument();
    expect(screen.queryByText(LOCAL_NOTICE)).not.toBeInTheDocument();
  });

  it('says a local model keeps the text on the server', async () => {
    mockedGet.mockResolvedValue(settings(null, true));
    render(<Form />);

    const notice = await screen.findByText(LOCAL_NOTICE);
    expect(notice.tagName).toBe('P');
    expect(notice.compareDocumentPosition(submitButton())).toBe(Node.DOCUMENT_POSITION_FOLLOWING);
    expect(screen.queryByText(/an AI provider/)).not.toBeInTheDocument();
  });

  it.each([
    ['a hosted provider', 'Groq', false],
    ['a local model', null, true],
  ])('shows no notice about %s on a read-only entry', async (_case, provider, local) => {
    mockedGet.mockResolvedValue(settings(provider, local));
    render(<Form readOnly />);

    await waitFor(() => {
      expect(mockedGet).toHaveBeenCalled();
    });
    await act(async () => {});
    expect(screen.queryByText(/your title, ingredients and method are/i)).not.toBeInTheDocument();
  });

  it('shows no notice when no provider is used', async () => {
    mockedGet.mockResolvedValue(settings());
    render(<Form />);

    await screen.findByText('0 of 12,000 characters');
    expect(screen.queryByText(/your title, ingredients and method are/i)).not.toBeInTheDocument();
  });

  // 014 (FR-009): without an analyzer the recipe is kept and waits.
  const notSetUp = () =>
    okResult({
      maxEntryCharacters: 12_000,
      aiConfigured: false,
      aiProvider: null,
      aiLocal: false,
    });
  const NOT_SET_UP =
    'AI analysis is not set up yet. Your recipe will be saved, and analysed once it is.';

  it('says analysis is not set up, as the only notice and above the submit button', async () => {
    mockedGet.mockResolvedValue(notSetUp());
    render(<Form />);

    const notice = await screen.findByText(NOT_SET_UP);
    expect(notice.tagName).toBe('P');
    expect(notice.compareDocumentPosition(submitButton())).toBe(Node.DOCUMENT_POSITION_FOLLOWING);
    expect(screen.queryByText(/your title, ingredients and method are/i)).not.toBeInTheDocument();
  });

  it('does not say it on a read-only entry', async () => {
    mockedGet.mockResolvedValue(notSetUp());
    render(<Form readOnly />);

    await waitFor(() => {
      expect(mockedGet).toHaveBeenCalled();
    });
    await act(async () => {});
    expect(screen.queryByText(NOT_SET_UP)).not.toBeInTheDocument();
  });

  // 012 (FR-009): one total over the three fields, counted in code points like the server.
  it('counts the characters of all three texts together', async () => {
    render(<Form initial={{ title: 'ab', ingredients: 'c😀', method: 'def' }} />);

    expect(await screen.findByText('7 of 12,000 characters')).not.toHaveClass('field__count--over');
  });

  it('marks the count over the limit and announces only the thresholds', async () => {
    mockedGet.mockResolvedValue(
      okResult({ maxEntryCharacters: 10, aiConfigured: true, aiProvider: null, aiLocal: false }),
    );
    render(<Form initial={{ title: 'abcd', ingredients: 'efgh', method: '' }} />);
    const method = screen.getByLabelText('Method');

    await screen.findByText('8 of 10 characters');
    const announcement = screen.getByTestId('total-announcement');
    expect(announcement).toHaveAttribute('aria-live', 'polite');
    expect(announcement).toBeEmptyDOMElement();

    fireEvent.change(method, { target: { value: 'i' } });
    expect(announcement).toHaveTextContent('You are close to the 10 character limit.');
    fireEvent.change(method, { target: { value: 'ijk' } });
    expect(announcement).toHaveTextContent('You are over the 10 character limit.');
    expect(screen.getByText('11 of 10 characters')).toHaveClass('field__count--over');
    expect(submitButton()).toBeEnabled();
  });

  it('lists the server’s total error against Method and keeps the typing', async () => {
    const message = 'Use at most 12,000 characters in total (now 12,345).';
    const user = userEvent.setup();
    render(
      <Form
        initial={ENTRY}
        onSubmit={() =>
          Promise.resolve({ fieldErrors: { entry: message }, transient: false, code: 'X' })
        }
      />,
    );

    await user.click(submitButton());

    expect(await screen.findByRole('link', { name: message })).toHaveAttribute('href', '#method');
    expect(screen.getByLabelText('Method')).toHaveValue(ENTRY.method);
  });
});

import { fireEvent, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { type ApiResult, postJson } from '../../api/client';
import { renderRoute } from '../../test/renderRoute';
import { ADD_MESSAGES, AddRecipePage } from './AddRecipePage';
import type { Submission } from './submissionsApi';
import { ID, okResult, submission } from './testData';

vi.mock('../../api/client', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../../api/client')>();
  return { ...actual, postJson: vi.fn() };
});

const mockedPost = vi.mocked(postJson);

describe('AddRecipePage', () => {
  afterEach(() => {
    mockedPost.mockReset();
  });

  it('has a heading, a labelled description field with its hint and a count', () => {
    renderRoute(<AddRecipePage />, { path: '/recipes/new' });

    expect(screen.getByRole('heading', { level: 1, name: 'Add a recipe' })).toBeInTheDocument();
    const field = screen.getByLabelText('Recipe description');
    expect(field).toHaveAccessibleDescription('Describe how you cook it, in your own words.');
    expect(field).toHaveAttribute('rows', '12');
    expect(screen.getByText('0 / 10,000')).toBeInTheDocument();
    expect(document.title).toBe('Add a recipe · CookNote');
  });

  it('shows a field error for blank text without sending', async () => {
    const user = userEvent.setup();
    renderRoute(<AddRecipePage />, { path: '/recipes/new' });

    await user.type(screen.getByLabelText('Recipe description'), '   ');
    await user.click(screen.getByRole('button', { name: 'Analyse Recipe' }));

    expect(screen.getByLabelText('Recipe description')).toHaveAccessibleDescription(
      expect.stringContaining(ADD_MESSAGES.required),
    );
    expect(mockedPost).not.toHaveBeenCalled();
  });

  it('shows a field error over 10,000 characters without sending', async () => {
    const user = userEvent.setup();
    renderRoute(<AddRecipePage />, { path: '/recipes/new' });

    fireEvent.change(screen.getByLabelText('Recipe description'), {
      target: { value: 'x'.repeat(10_001) },
    });
    await user.click(screen.getByRole('button', { name: 'Analyse Recipe' }));

    expect(screen.getByLabelText('Recipe description')).toHaveAttribute('aria-invalid', 'true');
    expect(screen.getAllByText(ADD_MESSAGES.tooLong).length).toBeGreaterThan(0);
    expect(mockedPost).not.toHaveBeenCalled();
  });

  it('is busy while sending, sends once on a double click and opens the submission', async () => {
    const user = userEvent.setup();
    let resolve: (value: ApiResult<Submission>) => void = () => undefined;
    mockedPost.mockReturnValue(
      new Promise((done) => {
        resolve = done;
      }),
    );
    renderRoute(<AddRecipePage />, { path: '/recipes/new' });

    await user.type(screen.getByLabelText('Recipe description'), 'Two onions, fried.');
    const button = screen.getByRole('button', { name: 'Analyse Recipe' });
    await user.dblClick(button);

    expect(screen.getByRole('button', { name: 'Sending…' })).toBeDisabled();
    expect(mockedPost).toHaveBeenCalledTimes(1);
    expect(mockedPost).toHaveBeenCalledWith('/api/v1/submissions', { text: 'Two onions, fried.' });

    resolve(okResult(submission(), 201));
    expect(await screen.findByTestId('location')).toHaveTextContent(`/submissions/${ID}`);
  });

  it('keeps the text and explains when the server cannot be reached', async () => {
    const user = userEvent.setup();
    mockedPost.mockResolvedValue({ kind: 'unreachable' });
    renderRoute(<AddRecipePage />, { path: '/recipes/new' });

    await user.type(screen.getByLabelText('Recipe description'), 'My grandmother’s dal');
    await user.click(screen.getByRole('button', { name: 'Analyse Recipe' }));

    expect(await screen.findByText(/can’t reach its server/)).toBeVisible();
    expect(screen.getByLabelText('Recipe description')).toHaveValue('My grandmother’s dal');
  });
});

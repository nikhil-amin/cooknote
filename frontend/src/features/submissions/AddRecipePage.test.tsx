import { screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { type ApiResult, postJson, postMultipart } from '../../api/client';
import { renderRoute } from '../../test/renderRoute';
import { ADD_INTRO, ADDED_MESSAGE, AddRecipePage } from './AddRecipePage';
import type { Submission } from './submissionsApi';
import { ENTRY, okResult, problem, submission } from './testData';

vi.mock('../../api/client', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../../api/client')>();
  return { ...actual, postJson: vi.fn(), postMultipart: vi.fn() };
});

const mockedPost = vi.mocked(postJson);
const mockedMultipart = vi.mocked(postMultipart);

async function type(user: ReturnType<typeof userEvent.setup>) {
  await user.type(screen.getByLabelText('Title'), ENTRY.title);
  await user.type(screen.getByLabelText('Ingredients'), ENTRY.ingredients);
  await user.type(screen.getByLabelText('Method'), ENTRY.method);
}

const addButton = () => screen.getByRole('button', { name: 'Add recipe' });

describe('AddRecipePage', () => {
  afterEach(() => {
    mockedPost.mockReset();
    mockedMultipart.mockReset();
  });

  it('has a heading, an introduction and the form', () => {
    renderRoute(<AddRecipePage />, { path: '/recipes/new' });

    expect(screen.getByRole('heading', { level: 1, name: 'Add a recipe' })).toBeInTheDocument();
    expect(screen.getByText(ADD_INTRO)).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Cancel' })).toHaveAttribute('href', '/');
    expect(document.title).toBe('Add a recipe · CookNote');
  });

  it('is busy while sending, sends once on a double click and goes to My Recipes', async () => {
    const user = userEvent.setup();
    let resolve: (value: ApiResult<Submission>) => void = () => undefined;
    mockedPost.mockReturnValue(
      new Promise((done) => {
        resolve = done;
      }),
    );
    renderRoute(<AddRecipePage />, { path: '/recipes/new' });

    await type(user);
    await user.dblClick(addButton());

    expect(screen.getByRole('button', { name: 'Adding…' })).toBeDisabled();
    expect(mockedPost).toHaveBeenCalledTimes(1);
    expect(mockedPost).toHaveBeenCalledWith('/api/v1/submissions', ENTRY);

    resolve(okResult(submission(), 201));
    const location = await screen.findByTestId('location');
    expect(location).toHaveTextContent(/^\/$/);
    expect(location).toHaveAttribute('data-state', JSON.stringify({ flash: ADDED_MESSAGE }));
  });

  it('keeps everything typed and explains when the server cannot be reached', async () => {
    const user = userEvent.setup();
    mockedPost.mockResolvedValue({ kind: 'unreachable' });
    renderRoute(<AddRecipePage />, { path: '/recipes/new' });

    await type(user);
    await user.click(addButton());

    expect(await screen.findByText(/can’t reach its server/)).toBeVisible();
    expect(screen.getByLabelText('Title')).toHaveValue(ENTRY.title);
    expect(screen.getByLabelText('Ingredients')).toHaveValue(ENTRY.ingredients);
    expect(screen.getByLabelText('Method')).toHaveValue(ENTRY.method);
  });

  it('shows the server’s field errors at their fields', async () => {
    const user = userEvent.setup();
    mockedPost.mockResolvedValue(
      problem(400, 'VALIDATION_FAILED', {
        errors: [{ field: 'method', code: 'TOO_LONG', message: 'The method is too long.' }],
      }),
    );
    renderRoute(<AddRecipePage />, { path: '/recipes/new' });

    await type(user);
    await user.click(addButton());

    expect(await screen.findByLabelText('Method')).toHaveAttribute('aria-invalid', 'true');
    expect(screen.getAllByText('The method is too long.').length).toBeGreaterThan(0);
  });
});

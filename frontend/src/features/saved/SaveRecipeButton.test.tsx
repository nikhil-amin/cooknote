import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { deleteJson, getJson, onNotAuthenticated, putJson } from '../../api/client';
import { makeAuth, renderRoute } from '../../test/renderRoute';
import { RECIPE_ID } from '../recipes/testData';
import { okResult, problem } from '../submissions/testData';
import { SaveRecipeButton } from './SaveRecipeButton';
import { savedState } from './testData';

vi.mock('../../api/client', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../../api/client')>();
  return { ...actual, getJson: vi.fn(), putJson: vi.fn(), deleteJson: vi.fn() };
});

const mockedGet = vi.mocked(getJson);
const mockedPut = vi.mocked(putJson);
const mockedDelete = vi.mocked(deleteJson);

const NAME = 'Paneer Butter Masala';
const NO_CONTENT = { kind: 'response', ok: true, status: 204, body: null } as const;

function show({ auth = makeAuth(), onUnavailable = vi.fn() } = {}) {
  renderRoute(<SaveRecipeButton recipeId={RECIPE_ID} name={NAME} onUnavailable={onUnavailable} />, {
    path: '/recipes/:id',
    url: `/recipes/${RECIPE_ID}`,
    auth,
  });
  return { onUnavailable };
}

const saveButton = () => screen.getByRole('button', { name: `Save ${NAME}` });
const removeButton = () => screen.getByRole('button', { name: 'Remove from Saved' });
const saved = () => screen.queryByText('Saved', { exact: true, selector: 'strong' });

describe('SaveRecipeButton', () => {
  afterEach(() => {
    vi.resetAllMocks();
    vi.unstubAllGlobals();
  });

  it('is disabled while it finds out whether the recipe is saved', () => {
    mockedGet.mockReturnValue(new Promise(() => undefined));
    show();

    expect(screen.getByRole('button', { name: 'Checking…' })).toBeDisabled();
  });

  it('saves, then says so with a way to Saved', async () => {
    mockedGet.mockResolvedValue(okResult(savedState(false)));
    mockedPut.mockResolvedValue(okResult(savedState(true)));
    const user = userEvent.setup();
    show();
    await screen.findByRole('button', { name: `Save ${NAME}` });
    expect(saved()).not.toBeInTheDocument();

    await user.click(saveButton());

    expect(await screen.findByRole('button', { name: 'Remove from Saved' })).toHaveFocus();
    expect(saved()).toBeVisible();
    expect(screen.getByRole('status')).toHaveTextContent('Saved. Find it in Saved.');
    expect(screen.getByRole('link', { name: 'Saved' })).toHaveAttribute('href', '/saved');
  });

  it('shows an already saved recipe as saved', async () => {
    mockedGet.mockResolvedValue(okResult(savedState(true)));
    show();

    expect(await screen.findByRole('button', { name: 'Remove from Saved' })).toBeVisible();
    expect(saved()).toBeVisible();
  });

  it('removes and offers Save again', async () => {
    mockedGet.mockResolvedValue(okResult(savedState(true)));
    mockedDelete.mockResolvedValue(NO_CONTENT);
    const user = userEvent.setup();
    show();
    await screen.findByRole('button', { name: 'Remove from Saved' });

    await user.click(removeButton());

    expect(await screen.findByRole('button', { name: `Save ${NAME}` })).toBeVisible();
    expect(saved()).not.toBeInTheDocument();
    expect(screen.getByRole('status')).toHaveTextContent('Removed from Saved.');
  });

  it('sends one request however often it is pressed while busy', async () => {
    mockedGet.mockResolvedValue(okResult(savedState(false)));
    mockedPut.mockReturnValue(new Promise(() => undefined));
    const user = userEvent.setup();
    show();
    await screen.findByRole('button', { name: `Save ${NAME}` });

    await user.click(saveButton());
    await user.click(saveButton());

    expect(saveButton()).toHaveAttribute('aria-disabled', 'true');
    expect(mockedPut).toHaveBeenCalledTimes(1);
  });

  it.each([
    ['saving', false],
    ['removing', true],
  ])('keeps the previous state and explains when %s fails', async (_, wasSaved) => {
    mockedGet.mockResolvedValue(okResult(savedState(wasSaved)));
    mockedPut.mockResolvedValue({ kind: 'unreachable' });
    mockedDelete.mockResolvedValue({ kind: 'unreachable' });
    const user = userEvent.setup();
    show();
    const button = await screen.findByRole('button', { name: /Save|Remove/ });

    await user.click(button);

    expect(await screen.findByRole('alert')).toHaveTextContent(/can’t reach its server/);
    expect(saved() !== null).toBe(wasSaved);
    expect(button).not.toHaveAttribute('aria-disabled');
  });

  it('offers Try again when the saved state cannot be read', async () => {
    mockedGet
      .mockResolvedValueOnce({ kind: 'unreachable' })
      .mockResolvedValueOnce(okResult(savedState(false)));
    const user = userEvent.setup();
    show();

    await user.click(await screen.findByRole('button', { name: 'Try again' }));

    expect(await screen.findByRole('button', { name: `Save ${NAME}` })).toBeVisible();
  });

  it('reports a recipe that has gone away', async () => {
    mockedGet.mockResolvedValue(okResult(savedState(false)));
    mockedPut.mockResolvedValue(problem(404, 'RECIPE_NOT_FOUND'));
    const user = userEvent.setup();
    const { onUnavailable } = show();
    await screen.findByRole('button', { name: `Save ${NAME}` });

    await user.click(saveButton());

    await waitFor(() => {
      expect(onUnavailable).toHaveBeenCalled();
    });
  });

  it('offers an administrator nothing and asks the server nothing', () => {
    show({ auth: makeAuth({ username: 'kitchen_ops', role: 'ADMIN' }) });

    expect(screen.queryByRole('button')).not.toBeInTheDocument();
    expect(screen.queryByRole('link')).not.toBeInTheDocument();
    expect(mockedGet).not.toHaveBeenCalled();
  });

  it('asks a visitor to log in, and to come back here', () => {
    show({ auth: makeAuth({ status: 'signed-out', username: null }) });

    expect(screen.getByRole('link', { name: 'Log in to save' })).toHaveAttribute(
      'href',
      `/login?returnTo=${encodeURIComponent(`/recipes/${RECIPE_ID}`)}`,
    );
    expect(screen.queryByRole('button')).not.toBeInTheDocument();
    expect(mockedGet).not.toHaveBeenCalled();
  });

  it.each([
    ['Save', false],
    ['Remove', true],
  ])('reports an ended session on %s and changes nothing', async (_, wasSaved) => {
    const actual = await vi.importActual<typeof import('../../api/client')>('../../api/client');
    mockedGet.mockResolvedValue(okResult(savedState(wasSaved)));
    mockedPut.mockImplementation(actual.putJson);
    mockedDelete.mockImplementation(actual.deleteJson);
    vi.stubGlobal(
      'fetch',
      vi.fn().mockResolvedValue(
        new Response(
          JSON.stringify({
            type: 'about:blank',
            title: 'Unauthorized',
            status: 401,
            code: 'NOT_AUTHENTICATED',
          }),
          { status: 401, headers: { 'Content-Type': 'application/problem+json' } },
        ),
      ),
    );
    const ended = vi.fn();
    const stop = onNotAuthenticated(ended);
    const user = userEvent.setup();
    show();

    await user.click(await screen.findByRole('button', { name: /Save|Remove/ }));

    await waitFor(() => {
      expect(ended).toHaveBeenCalled();
    });
    // Whatever was true before is still what is shown.
    expect(saved() !== null).toBe(wasSaved);
    stop();
  });
});

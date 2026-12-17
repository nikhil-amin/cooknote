import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { useState } from 'react';
import { MemoryRouter } from 'react-router';
import { afterEach, beforeAll, describe, expect, it, vi } from 'vitest';
import { putJson } from '../../api/client';
import { okResult, problem } from '../submissions/testData';
import type { Recipe } from './recipesApi';
import { recipe, RECIPE_ID } from './testData';
import { VisibilitySection } from './VisibilitySection';

vi.mock('../../api/client', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../../api/client')>();
  return { ...actual, putJson: vi.fn() };
});

const mockedPut = vi.mocked(putJson);

const PUBLISHED = '2026-12-11T08:00:00Z';
const ANNOUNCEMENT =
  'This recipe is now public. Anyone with the link can see it, and it appears in Explore.';

/** Keeps the recipe in state, as the details page does. */
function Harness({ initial }: { initial: Recipe }) {
  const [current, setCurrent] = useState(initial);
  return (
    <VisibilitySection
      recipe={current}
      onChange={(change) => {
        setCurrent((previous) => ({ ...previous, ...change }));
      }}
    />
  );
}

function show(initial: Recipe = recipe()) {
  const user = userEvent.setup();
  render(
    <MemoryRouter>
      <Harness initial={initial} />
    </MemoryRouter>,
  );
  return user;
}

const statusLine = () => screen.getByTestId('visibility-status');

describe('VisibilitySection', () => {
  // jsdom has the element but not its modal methods.
  beforeAll(() => {
    HTMLDialogElement.prototype.showModal = function showModal(this: HTMLDialogElement) {
      this.open = true;
    };
    HTMLDialogElement.prototype.close = function close(this: HTMLDialogElement) {
      this.open = false;
      this.dispatchEvent(new Event('close'));
    };
  });

  afterEach(() => {
    mockedPut.mockReset();
  });

  it('says that a private recipe is only for its owner, and offers no sharing', () => {
    show();

    expect(screen.getByRole('region', { name: 'Visibility' })).toBeVisible();
    expect(statusLine()).toHaveTextContent('Private — only you can see this recipe.');
    expect(screen.getByRole('button', { name: 'Make public' })).toBeEnabled();
    expect(screen.queryByRole('button', { name: 'Copy link' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Make private' })).not.toBeInTheDocument();
  });

  it('is busy and disabled while making the recipe public', async () => {
    mockedPut.mockReturnValue(new Promise(() => undefined));
    const user = show();

    await user.click(screen.getByRole('button', { name: 'Make public' }));

    expect(screen.getByRole('button', { name: 'Making public…' })).toBeDisabled();
    expect(mockedPut).toHaveBeenCalledTimes(1);
  });

  it('updates the status line, announces success and offers sharing', async () => {
    mockedPut.mockResolvedValue(
      okResult({ id: RECIPE_ID, visibility: 'PUBLIC', publishedAt: PUBLISHED }),
    );
    const user = show();

    await user.click(screen.getByRole('button', { name: 'Make public' }));

    expect(await screen.findByText(ANNOUNCEMENT)).toHaveAttribute('role', 'status');
    expect(statusLine()).toHaveTextContent(
      'Public — published December 11, 2026. Anyone with the link can see it, and it appears in Explore.',
    );
    expect(statusLine()).toHaveFocus();
    expect(screen.getByRole('button', { name: 'Copy link' })).toBeVisible();
    expect(screen.getByRole('button', { name: 'Make private' })).toBeVisible();
  });

  it('sprinkles salt over the section when the recipe is published', async () => {
    mockedPut.mockResolvedValue(
      okResult({ id: RECIPE_ID, visibility: 'PUBLIC', publishedAt: PUBLISHED }),
    );
    const user = show();

    expect(screen.queryByTestId('salt-shower')).not.toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Make public' }));

    expect(await screen.findByTestId('salt-shower')).toHaveAttribute('aria-hidden', 'true');
  });

  it.each([
    ['a server it cannot reach', { kind: 'unreachable' } as const, /can’t reach its server/],
    ['a deleted recipe', problem(404, 'RECIPE_NOT_FOUND'), /This recipe no longer exists\./],
  ])('keeps the previous state and explains %s', async (_, result, message) => {
    mockedPut.mockResolvedValue(result);
    const user = show();

    await user.click(screen.getByRole('button', { name: 'Make public' }));

    expect(await screen.findByRole('alert')).toHaveTextContent(message);
    expect(statusLine()).toHaveTextContent('Private');
    expect(screen.getByRole('button', { name: 'Make public' })).toBeEnabled();
  });

  it('asks before making a public recipe private, then shows the new state', async () => {
    mockedPut.mockResolvedValue(
      okResult({ id: RECIPE_ID, visibility: 'PRIVATE', publishedAt: null }),
    );
    const user = show(recipe({ visibility: 'PUBLIC', publishedAt: PUBLISHED }));

    await user.click(screen.getByRole('button', { name: 'Make private' }));
    const dialog = screen.getByRole('dialog', { name: 'Make this recipe private?' });
    expect(mockedPut).not.toHaveBeenCalled();
    await user.click(within(dialog).getByRole('button', { name: 'Make private' }));

    expect(await screen.findByText('This recipe is now private.')).toHaveAttribute(
      'role',
      'status',
    );
    expect(statusLine()).toHaveTextContent('Private — only you can see this recipe.');
    expect(statusLine()).toHaveFocus();
    expect(screen.queryByRole('group', { name: 'Share this recipe' })).not.toBeInTheDocument();
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Make public' })).toBeEnabled();
  });

  it('shows Share for a public recipe', () => {
    show(recipe({ visibility: 'PUBLIC', publishedAt: PUBLISHED }));

    expect(screen.getByRole('group', { name: 'Share this recipe' })).toBeVisible();
  });
});

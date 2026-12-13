import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { getJson } from '../../api/client';
import { entries, entry, okResult } from '../submissions/testData';
import { InReviewGroup } from './InReviewGroup';

vi.mock('../../api/client', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../../api/client')>();
  return { ...actual, getJson: vi.fn() };
});

const mockedGet = vi.mocked(getJson);

const DAL = entry({ id: 'dal', title: 'Dal', status: 'PROCESSING' });
const SOUP = entry({ id: 'soup', title: 'Soup', status: 'FAILED' });

function show(hidden = false) {
  const onCount = vi.fn();
  const onEntryLeft = vi.fn();
  render(
    <MemoryRouter>
      <InReviewGroup hidden={hidden} onCount={onCount} onEntryLeft={onEntryLeft} />
    </MemoryRouter>,
  );
  return { onCount, onEntryLeft };
}

describe('InReviewGroup', () => {
  afterEach(() => {
    mockedGet.mockReset();
  });

  it('lists each entry with its state in words and a link to it', async () => {
    mockedGet.mockResolvedValue(okResult(entries([DAL, SOUP])));

    const { onCount } = show();

    expect(await screen.findByRole('heading', { name: 'In review (2)' })).toBeInTheDocument();
    const dal = screen.getByRole('link', { name: /Dal/ });
    expect(dal).toHaveAttribute('href', '/in-review/dal');
    expect(dal).toHaveTextContent('In review');
    expect(screen.getByRole('link', { name: /Soup/ })).toHaveTextContent('Needs attention');
    await waitFor(() => {
      expect(onCount).toHaveBeenLastCalledWith(2);
    });
  });

  it('shows nothing without entries, but reports the count', async () => {
    mockedGet.mockResolvedValue(okResult(entries([])));

    const { onCount } = show();

    await waitFor(() => {
      expect(onCount).toHaveBeenCalledWith(0);
    });
    expect(screen.queryByRole('heading')).not.toBeInTheDocument();
  });

  it('marks the count as partial and shows the rest on request', async () => {
    mockedGet.mockImplementation((url: string) =>
      Promise.resolve(
        okResult(
          url.includes('page=0')
            ? entries([SOUP], true)
            : entries([{ ...SOUP, id: 'b' }], false, 1),
        ),
      ),
    );
    const user = userEvent.setup();
    show();

    expect(await screen.findByRole('heading', { name: 'In review (1+)' })).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Show more' }));

    expect(await screen.findByRole('heading', { name: 'In review (2)' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Show more' })).not.toBeInTheDocument();
  });

  it('removes an entry that has been saved and says that one left', async () => {
    mockedGet
      .mockResolvedValueOnce(okResult(entries([DAL])))
      .mockResolvedValue(okResult(entries()));

    const { onEntryLeft } = show();
    await screen.findByRole('link', { name: /Dal/ });

    await waitFor(
      () => {
        expect(onEntryLeft).toHaveBeenCalledTimes(1);
      },
      { timeout: 3000 },
    );
    expect(screen.queryByRole('heading')).not.toBeInTheDocument();
  });

  it('stops looking when nothing is waiting or being reviewed', async () => {
    mockedGet.mockResolvedValue(okResult(entries([SOUP])));

    show();
    await screen.findByRole('link', { name: /Soup/ });
    // Longer than the first wait before a second look.
    await new Promise((resolve) => setTimeout(resolve, 1_500));

    expect(mockedGet).toHaveBeenCalledTimes(1);
  });

  it('keeps watching while hidden', async () => {
    mockedGet
      .mockResolvedValueOnce(okResult(entries([DAL])))
      .mockResolvedValue(okResult(entries()));

    const { onEntryLeft } = show(true);

    await waitFor(
      () => {
        expect(onEntryLeft).toHaveBeenCalledTimes(1);
      },
      { timeout: 3000 },
    );
    expect(screen.queryByRole('heading')).not.toBeInTheDocument();
  });
});

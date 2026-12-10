import { render, screen } from '@testing-library/react';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { getJson, type ApiResult } from '../../api/client';
import { StatusPage } from './StatusPage';
import type { SystemStatus } from './useSystemStatus';

vi.mock('../../api/client', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../../api/client')>();
  return { ...actual, getJson: vi.fn() };
});

const mockedGetJson = vi.mocked(getJson);

function respondWith(result: ApiResult<SystemStatus>) {
  mockedGetJson.mockResolvedValue(result);
}

const healthy: SystemStatus = {
  status: 'UP',
  components: { backend: 'UP', database: 'UP' },
  checkedAt: '2026-12-09T10:15:30Z',
};

const degraded: SystemStatus = {
  status: 'DEGRADED',
  components: { backend: 'UP', database: 'DOWN' },
  checkedAt: '2026-12-09T10:16:02Z',
};

describe('StatusPage', () => {
  afterEach(() => {
    mockedGetJson.mockReset();
  });

  it('shows the CookNote heading and tagline', async () => {
    respondWith({ kind: 'response', ok: true, status: 200, body: healthy });

    render(<StatusPage />);

    expect(screen.getByRole('heading', { level: 1, name: 'CookNote' })).toBeInTheDocument();
    expect(screen.getByText('Your recipes, your way.')).toBeInTheDocument();
    await screen.findByText('Backend: running');
  });

  it('shows healthy component states in text', async () => {
    respondWith({ kind: 'response', ok: true, status: 200, body: healthy });

    render(<StatusPage />);

    expect(await screen.findByText('Backend: running')).toBeInTheDocument();
    expect(screen.getByText('Database: connected')).toBeInTheDocument();
    expect(mockedGetJson).toHaveBeenCalledWith('/api/v1/status');
  });

  it('shows the database as unavailable when degraded (503)', async () => {
    respondWith({ kind: 'response', ok: false, status: 503, body: degraded });

    render(<StatusPage />);

    expect(await screen.findByText('Database: unavailable')).toBeInTheDocument();
    expect(screen.getByText('Backend: running')).toBeInTheDocument();
  });

  it('shows a backend unreachable message when the request fails', async () => {
    respondWith({ kind: 'unreachable' });

    render(<StatusPage />);

    expect(await screen.findByText(/backend unreachable/i)).toBeInTheDocument();
    expect(screen.queryByText('Database: connected')).not.toBeInTheDocument();
  });

  it('treats an unexpected status as unreachable', async () => {
    respondWith({ kind: 'response', ok: false, status: 502, body: null });

    render(<StatusPage />);

    expect(await screen.findByText(/backend unreachable/i)).toBeInTheDocument();
  });
});

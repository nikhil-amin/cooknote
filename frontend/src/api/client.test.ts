import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import {
  deleteJson,
  getJson,
  onNotAuthenticated,
  postJson,
  postMultipart,
  problemOf,
  putJson,
  putMultipart,
} from './client';

function jsonResponse(status: number, body: unknown, contentType = 'application/json'): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': contentType },
  });
}

function problem(status: number, code: string, extra: Record<string, unknown> = {}): Response {
  return jsonResponse(
    status,
    {
      type: 'about:blank',
      title: 'Problem',
      status,
      detail: 'Something happened.',
      instance: '/api/v1/x',
      code,
      ...extra,
    },
    'application/problem+json',
  );
}

const fetchMock = vi.fn<typeof fetch>();

function headersOfCall(index: number): Record<string, string> {
  const init = fetchMock.mock.calls[index]?.[1];
  return (init?.headers ?? {}) as Record<string, string>;
}

describe('api client', () => {
  beforeEach(() => {
    vi.stubGlobal('fetch', fetchMock);
    document.cookie = 'XSRF-TOKEN=token-123; path=/';
  });

  afterEach(() => {
    fetchMock.mockReset();
    vi.unstubAllGlobals();
    document.cookie = 'XSRF-TOKEN=; expires=Thu, 01 Jan 1970 00:00:00 GMT; path=/';
  });

  it('sends the CSRF header and JSON body on POST', async () => {
    fetchMock.mockResolvedValue(jsonResponse(201, { username: 'Cook_Book' }));

    const result = await postJson<{ username: string }>('/api/v1/accounts', {
      username: 'Cook_Book',
    });

    expect(result).toEqual({
      kind: 'response',
      ok: true,
      status: 201,
      body: { username: 'Cook_Book' },
    });
    const init = fetchMock.mock.calls[0]?.[1];
    expect(init?.method).toBe('POST');
    expect(init?.body).toBe(JSON.stringify({ username: 'Cook_Book' }));
    expect(headersOfCall(0)['X-XSRF-TOKEN']).toBe('token-123');
    expect(headersOfCall(0)['Content-Type']).toBe('application/json');
  });

  it('sends the CSRF header on PUT and DELETE', async () => {
    fetchMock.mockImplementation(() => Promise.resolve(new Response(null, { status: 204 })));

    await putJson('/api/v1/account/password', { a: 1 });
    await deleteJson('/api/v1/session');

    expect(fetchMock.mock.calls[0]?.[1]?.method).toBe('PUT');
    expect(fetchMock.mock.calls[1]?.[1]?.method).toBe('DELETE');
    expect(headersOfCall(0)['X-XSRF-TOKEN']).toBe('token-123');
    expect(headersOfCall(1)['X-XSRF-TOKEN']).toBe('token-123');
    expect(headersOfCall(1)['Content-Type']).toBeUndefined();
  });

  it('sends a multipart form with the CSRF header and no Content-Type', async () => {
    fetchMock.mockImplementation(() => Promise.resolve(jsonResponse(200, { ok: true })));
    const form = new FormData();
    form.append('photo', new File(['x'], 'dish.jpg', { type: 'image/jpeg' }));

    await postMultipart('/api/v1/submissions/1/recipe', form);
    await putMultipart('/api/v1/recipes/1/photo', form);

    expect(fetchMock.mock.calls[0]?.[1]?.method).toBe('POST');
    expect(fetchMock.mock.calls[1]?.[1]?.method).toBe('PUT');
    for (const index of [0, 1]) {
      expect(fetchMock.mock.calls[index]?.[1]?.body).toBe(form);
      expect(headersOfCall(index)['X-XSRF-TOKEN']).toBe('token-123');
      expect(headersOfCall(index)['Content-Type']).toBeUndefined();
    }
  });

  it('maps multipart errors and refreshes the CSRF token like other changes', async () => {
    fetchMock
      .mockResolvedValueOnce(problem(413, 'PHOTO_TOO_LARGE'))
      .mockResolvedValueOnce(problem(403, 'CSRF_TOKEN_INVALID'))
      .mockResolvedValueOnce(jsonResponse(200, { authenticated: true }))
      .mockRejectedValueOnce(new TypeError('offline'));
    const form = new FormData();

    const tooLarge = await putMultipart('/api/v1/recipes/1/photo', form);
    const staleToken = await putMultipart('/api/v1/recipes/1/photo', form);
    const offline = await putMultipart('/api/v1/recipes/1/photo', form);

    expect(problemOf(tooLarge)?.code).toBe('PHOTO_TOO_LARGE');
    expect(problemOf(staleToken)?.code).toBe('CSRF_TOKEN_INVALID');
    expect(fetchMock.mock.calls[2]?.[0]).toBe('/api/v1/session');
    expect(fetchMock).toHaveBeenCalledTimes(4);
    expect(offline).toEqual({ kind: 'unreachable' });
  });

  it('does not send the CSRF header on GET', async () => {
    fetchMock.mockResolvedValue(jsonResponse(200, { authenticated: false }));

    await getJson('/api/v1/session');

    expect(headersOfCall(0)['X-XSRF-TOKEN']).toBeUndefined();
  });

  it('parses problem details with field errors', async () => {
    fetchMock.mockResolvedValue(
      problem(400, 'VALIDATION_FAILED', {
        errors: [{ field: 'password', code: 'PASSWORD_TOO_SHORT', message: 'Use at least 8.' }],
      }),
    );

    const result = await postJson('/api/v1/accounts', {});

    const details = problemOf(result);
    expect(details?.code).toBe('VALIDATION_FAILED');
    expect(details?.errors).toEqual([
      { field: 'password', code: 'PASSWORD_TOO_SHORT', message: 'Use at least 8.' },
    ]);
  });

  it('resolves to unreachable instead of throwing on a network failure', async () => {
    fetchMock.mockRejectedValue(new TypeError('Failed to fetch'));

    await expect(postJson('/api/v1/session', {})).resolves.toEqual({ kind: 'unreachable' });
    await expect(getJson('/api/v1/session')).resolves.toEqual({ kind: 'unreachable' });
  });

  it('refreshes the CSRF token once after CSRF_TOKEN_INVALID and does not resend', async () => {
    fetchMock
      .mockResolvedValueOnce(problem(403, 'CSRF_TOKEN_INVALID'))
      .mockResolvedValueOnce(jsonResponse(200, { authenticated: true }));

    const result = await putJson('/api/v1/account/username', { username: 'New_Name' });

    expect(problemOf(result)?.code).toBe('CSRF_TOKEN_INVALID');
    expect(fetchMock).toHaveBeenCalledTimes(2);
    expect(fetchMock.mock.calls[1]?.[0]).toBe('/api/v1/session');
    expect(fetchMock.mock.calls[1]?.[1]?.method).toBe('GET');
  });

  it('notifies listeners about NOT_AUTHENTICATED only', async () => {
    const listener = vi.fn();
    const remove = onNotAuthenticated(listener);
    fetchMock
      .mockResolvedValueOnce(problem(401, 'INVALID_CREDENTIALS'))
      .mockResolvedValueOnce(problem(401, 'NOT_AUTHENTICATED'));

    await postJson('/api/v1/session', {});
    expect(listener).not.toHaveBeenCalled();

    await getJson('/api/v1/account');
    expect(listener).toHaveBeenCalledTimes(1);
    remove();
  });
});

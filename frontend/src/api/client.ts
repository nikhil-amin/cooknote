import { trackRequest } from './slowRequests';

/** One field problem in a 400 VALIDATION_FAILED response. */
export interface FieldProblem {
  field: string;
  code: string;
  message: string;
}

/** RFC 9457 problem details, as returned by the backend for every API error. */
export interface ProblemDetail {
  type: string;
  title: string;
  status: number;
  detail: string;
  instance: string;
  code?: string;
  correlationId?: string;
  /** Field problems of a VALIDATION_FAILED response. */
  errors?: FieldProblem[];
  /** Field a USERNAME_UNAVAILABLE problem refers to. */
  field?: string;
  /** Wait before retrying a LOGIN_THROTTLED request. */
  retryAfterSeconds?: number;
}

/** The backend answered (any HTTP status). `body` is the parsed JSON, or null if not JSON. */
export interface HttpResult<T> {
  kind: 'response';
  ok: boolean;
  status: number;
  body: T | ProblemDetail | null;
}

/** The backend could not be reached (network failure, proxy error, aborted request). */
export interface UnreachableResult {
  kind: 'unreachable';
}

export type ApiResult<T> = HttpResult<T> | UnreachableResult;

const PROBLEM_JSON = 'application/problem+json';
const JSON_TYPE = 'application/json';
const CSRF_COOKIE = 'XSRF-TOKEN';
const CSRF_HEADER = 'X-XSRF-TOKEN';
export const SESSION_PATH = '/api/v1/session';

type UnauthorizedListener = () => void;
const unauthorizedListeners = new Set<UnauthorizedListener>();

/**
 * Registers a listener for 401 NOT_AUTHENTICATED responses (the session has ended). Returns a
 * function that removes it.
 */
export function onNotAuthenticated(listener: UnauthorizedListener): () => void {
  unauthorizedListeners.add(listener);
  return () => {
    unauthorizedListeners.delete(listener);
  };
}

/** Performs a GET request. Never throws: network failures resolve to `{ kind: 'unreachable' }`. */
export async function getJson<T>(path: string, init?: RequestInit): Promise<ApiResult<T>> {
  return send<T>(path, { ...init, method: 'GET' });
}

/** POST with a JSON body and the CSRF header. Never throws. */
export function postJson<T>(path: string, body?: unknown): Promise<ApiResult<T>> {
  return sendStateChanging<T>('POST', path, body);
}

/** PUT with a JSON body and the CSRF header. Never throws. */
export function putJson<T>(path: string, body?: unknown): Promise<ApiResult<T>> {
  return sendStateChanging<T>('PUT', path, body);
}

/**
 * POST of a multipart form (for example a recipe with a photo) with the CSRF header. The browser
 * sets the multipart Content-Type with its boundary, so none is set here. Never
 * throws.
 */
export function postMultipart<T>(path: string, form: FormData): Promise<ApiResult<T>> {
  return sendStateChanging<T>('POST', path, form);
}

/** PUT of a multipart form with the CSRF header, as {@link postMultipart}. Never throws. */
export function putMultipart<T>(path: string, form: FormData): Promise<ApiResult<T>> {
  return sendStateChanging<T>('PUT', path, form);
}

/** DELETE with the CSRF header. Never throws. */
export function deleteJson<T>(path: string): Promise<ApiResult<T>> {
  return sendStateChanging<T>('DELETE', path, undefined);
}

function isProblemDetail(value: unknown): value is ProblemDetail {
  if (typeof value !== 'object' || value === null) {
    return false;
  }
  const candidate = value as Record<string, unknown>;
  return (
    typeof candidate.type === 'string' &&
    typeof candidate.title === 'string' &&
    typeof candidate.status === 'number'
  );
}

/** The problem details of a failed response, if it has any. */
export function problemOf<T>(result: ApiResult<T>): ProblemDetail | null {
  return result.kind === 'response' && !result.ok && isProblemDetail(result.body)
    ? result.body
    : null;
}

/** Reads the CSRF token the backend put in the script-readable XSRF-TOKEN cookie. */
function readCsrfToken(): string | null {
  for (const part of document.cookie.split(';')) {
    const [name, ...rest] = part.trim().split('=');
    if (name === CSRF_COOKIE) {
      return decodeURIComponent(rest.join('='));
    }
  }
  return null;
}

async function sendStateChanging<T>(
  method: 'POST' | 'PUT' | 'DELETE',
  path: string,
  body: unknown,
): Promise<ApiResult<T>> {
  const headers: Record<string, string> = {};
  const token = readCsrfToken();
  if (token !== null) {
    headers[CSRF_HEADER] = token;
  }
  const multipart = body instanceof FormData;
  if (body !== undefined && !multipart) {
    headers['Content-Type'] = JSON_TYPE;
  }

  const result = await send<T>(path, {
    method,
    headers,
    body: body === undefined ? undefined : multipart ? body : JSON.stringify(body),
  });

  // A stale or missing token: fetch a fresh one for the next attempt, but never resend this
  // request automatically, so nothing is ever submitted twice.
  if (problemOf(result)?.code === 'CSRF_TOKEN_INVALID') {
    await send(SESSION_PATH, { method: 'GET' });
  }
  return result;
}

async function send<T>(path: string, init: RequestInit): Promise<ApiResult<T>> {
  let response: Response;
  try {
    // After a quiet spell the backend takes a few seconds to wake; WakingUpNotice says so.
    response = await trackRequest(
      fetch(path, {
        ...init,
        credentials: 'same-origin',
        headers: {
          Accept: `${JSON_TYPE}, ${PROBLEM_JSON}`,
          ...(init.headers as Record<string, string>),
        },
      }),
    );
  } catch {
    return { kind: 'unreachable' };
  }

  const contentType = response.headers.get('Content-Type') ?? '';
  let body: T | ProblemDetail | null = null;
  if (contentType.includes(JSON_TYPE) || contentType.includes(PROBLEM_JSON)) {
    try {
      body = (await response.json()) as T | ProblemDetail;
    } catch {
      body = null;
    }
  }

  const result: HttpResult<T> = {
    kind: 'response',
    ok: response.ok,
    status: response.status,
    body,
  };
  if (response.status === 401 && isProblemDetail(body) && body.code === 'NOT_AUTHENTICATED') {
    unauthorizedListeners.forEach((listener) => {
      listener();
    });
  }
  return result;
}

/** RFC 9457 problem details, as returned by the backend for every API error. */
export interface ProblemDetail {
  type: string;
  title: string;
  status: number;
  detail: string;
  instance: string;
  code?: string;
  correlationId?: string;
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

/** Performs a GET request. Never throws: network failures resolve to `{ kind: 'unreachable' }`. */
export async function getJson<T>(path: string, init?: RequestInit): Promise<ApiResult<T>> {
  let response: Response;
  try {
    response = await fetch(path, {
      ...init,
      method: 'GET',
      headers: { Accept: `${JSON_TYPE}, ${PROBLEM_JSON}` },
    });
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

  return { kind: 'response', ok: response.ok, status: response.status, body };
}

export function isProblemDetail(value: unknown): value is ProblemDetail {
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

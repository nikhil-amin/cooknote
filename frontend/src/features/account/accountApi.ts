import {
  type ApiResult,
  deleteJson,
  getJson,
  postJson,
  problemOf,
  putJson,
  SESSION_PATH,
} from '../../api/client';
import { type Role, toRole } from '../../auth/authContext';

/** The signed-in account as the API shows it (contracts/accounts-api.md AccountResponse). */
export interface Account {
  username: string;
  role: Role;
}

/** Why a form submit failed, mapped to what the screen shows (ui-screens.md error table). */
export interface FormFailure {
  /** Message per form field id. */
  fieldErrors: Partial<Record<string, string>>;
  /** Message for the whole form. */
  message?: string;
  /** The problem `code`, if the backend sent one. */
  code?: string;
  /** Seconds to wait before retrying a throttled login. */
  retryAfterSeconds?: number;
  /** True when the request failed for a reason unrelated to the input (network, 5xx). */
  transient: boolean;
}

export type Outcome<T> = { ok: true; value: T } | { ok: false; failure: FormFailure };

export const MESSAGES = {
  unreachable: 'CookNote can’t reach its server right now. Please try again.',
  serverError: 'Something went wrong on our side. Please try again.',
  csrf: 'Something went wrong. Please try again.',
  sessionEnded: 'Your session has ended. Please log in again.',
  concurrent: 'Your account was changed elsewhere. Please try again.',
  unavailable: 'This username is not available.',
} as const;

export interface FailureOptions {
  /** Field that shows CURRENT_PASSWORD_INCORRECT. */
  currentPasswordField?: string;
}

/** Maps a failed API result to field and form messages. */
export function toFailure(result: ApiResult<unknown>, options: FailureOptions = {}): FormFailure {
  if (result.kind === 'unreachable') {
    return { fieldErrors: {}, message: MESSAGES.unreachable, transient: true };
  }
  const problem = problemOf(result);
  const code = problem?.code;
  switch (code) {
    case 'VALIDATION_FAILED': {
      const fieldErrors: Partial<Record<string, string>> = {};
      for (const error of problem?.errors ?? []) {
        fieldErrors[error.field] ??= error.message;
      }
      return { fieldErrors, code, transient: false };
    }
    case 'USERNAME_UNAVAILABLE':
      return {
        fieldErrors: { [problem?.field ?? 'username']: MESSAGES.unavailable },
        code,
        transient: false,
      };
    case 'CURRENT_PASSWORD_INCORRECT':
      return {
        fieldErrors: { [options.currentPasswordField ?? 'currentPassword']: problem?.detail },
        code,
        transient: false,
      };
    case 'INVALID_CREDENTIALS':
      return { fieldErrors: {}, message: problem?.detail, code, transient: false };
    case 'LOGIN_THROTTLED': {
      const seconds = problem?.retryAfterSeconds ?? 60;
      const minutes = Math.max(1, Math.ceil(seconds / 60));
      return {
        fieldErrors: {},
        message: `Too many attempts. Try again in ${String(minutes)} ${minutes === 1 ? 'minute' : 'minutes'}.`,
        code,
        retryAfterSeconds: seconds,
        transient: false,
      };
    }
    case 'CSRF_TOKEN_INVALID':
      return { fieldErrors: {}, message: MESSAGES.csrf, code, transient: true };
    case 'NOT_AUTHENTICATED':
      return { fieldErrors: {}, message: MESSAGES.sessionEnded, code, transient: true };
    case 'ACCOUNT_CHANGED_CONCURRENTLY':
      return { fieldErrors: {}, message: MESSAGES.concurrent, code, transient: false };
    case undefined:
    default:
      if (code !== undefined && problem !== null) {
        return { fieldErrors: {}, message: problem.detail, code, transient: false };
      }
      return { fieldErrors: {}, message: MESSAGES.serverError, transient: true };
  }
}

function accountOutcome(result: ApiResult<Account>): Outcome<Account> {
  if (result.kind === 'response' && result.ok && isAccount(result.body)) {
    const { username, role } = result.body;
    return { ok: true, value: { username, role: toRole(role) } };
  }
  return { ok: false, failure: toFailure(result) };
}

function isAccount(value: unknown): value is Account {
  return (
    typeof value === 'object' &&
    value !== null &&
    typeof (value as Record<string, unknown>).username === 'string'
  );
}

export interface RegistrationInput {
  username: string;
  password: string;
  passwordConfirmation: string;
}

/** POST /api/v1/accounts: creates the account and signs it in. */
export async function register(input: RegistrationInput): Promise<Outcome<Account>> {
  return accountOutcome(await postJson<Account>('/api/v1/accounts', input));
}

/** GET /api/v1/account: the signed-in account. */
export async function getAccount(): Promise<Outcome<Account>> {
  return accountOutcome(await getJson<Account>('/api/v1/account'));
}

/** POST /api/v1/session: logs in; the username is matched ignoring case. */
export async function login(username: string, password: string): Promise<Outcome<Account>> {
  return accountOutcome(await postJson<Account>(SESSION_PATH, { username, password }));
}

/** DELETE /api/v1/session: ends the current session only. */
export async function logout(): Promise<Outcome<null>> {
  return noContentOutcome(await deleteJson<null>(SESSION_PATH));
}

export interface PasswordChangeInput {
  currentPassword: string;
  newPassword: string;
  newPasswordConfirmation: string;
}

/** PUT /api/v1/account/password: other sessions end; this one continues with a new ID. */
export async function changePassword(input: PasswordChangeInput): Promise<Outcome<null>> {
  return noContentOutcome(await putJson<null>('/api/v1/account/password', input), {
    currentPasswordField: 'currentPassword',
  });
}

function noContentOutcome(result: ApiResult<unknown>, options?: FailureOptions): Outcome<null> {
  if (result.kind === 'response' && result.ok) {
    return { ok: true, value: null };
  }
  return { ok: false, failure: toFailure(result, options) };
}

/** GET /api/v1/account/username-availability (contracts/accounts-api.md). */
export interface UsernameAvailability {
  username: string;
  available: boolean;
  reason?: 'UNAVAILABLE' | 'USERNAME_INVALID';
}

/** Advisory check; the change itself re-checks (FR-008). */
export async function checkUsername(candidate: string): Promise<Outcome<UsernameAvailability>> {
  const result = await getJson<UsernameAvailability>(
    `/api/v1/account/username-availability?username=${encodeURIComponent(candidate)}`,
  );
  if (result.kind === 'response' && result.ok && isAvailability(result.body)) {
    return { ok: true, value: result.body };
  }
  return { ok: false, failure: toFailure(result) };
}

function isAvailability(value: unknown): value is UsernameAvailability {
  return (
    typeof value === 'object' &&
    value !== null &&
    typeof (value as Record<string, unknown>).username === 'string' &&
    typeof (value as Record<string, unknown>).available === 'boolean'
  );
}

/** PUT /api/v1/account/username: renames the account; the session continues (FR-024). */
export async function changeUsername(username: string): Promise<Outcome<Account>> {
  return accountOutcome(await putJson<Account>('/api/v1/account/username', { username }));
}

/** POST /api/v1/account/deletion: removes the account and every session (FR-016, FR-023). */
export async function deleteAccount(password: string): Promise<Outcome<null>> {
  return noContentOutcome(await postJson<null>('/api/v1/account/deletion', { password }), {
    currentPasswordField: 'password',
  });
}

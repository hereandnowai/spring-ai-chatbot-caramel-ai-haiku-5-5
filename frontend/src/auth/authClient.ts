import { FALLBACK_MESSAGES } from '../api/errorMessages';
import type { ApiError, ChatErrorCode } from '../types/chat';

/** The signed-in account, as the backend returns it. The password and session are never here. */
export interface AuthUser {
  id: string;
  email: string;
}

/**
 * A sign-up or sign-in failure. `code` and `message` come from the backend. `field` names the form
 * input the message belongs to, and is set only for validation errors (002 contracts).
 */
export class AuthError extends Error {
  readonly code: ChatErrorCode;
  readonly field?: 'email' | 'password';
  readonly retryAfterSeconds?: number;

  constructor(apiError: ApiError) {
    super(apiError.message);
    this.name = 'AuthError';
    this.code = apiError.code;
    this.field = apiError.field;
    this.retryAfterSeconds = apiError.retryAfterSeconds;
  }
}

/**
 * A chat call got `401`: the session has ended (idle limit, absolute limit, or sign-out in another
 * tab). The text is not an error to show; the chat keeps the draft and asks the user to sign in
 * again (002 FR-015).
 */
export class SessionExpiredError extends Error {
  constructor() {
    super('Your session has expired. Please sign in again.');
    this.name = 'SessionExpiredError';
  }
}

const CSRF_COOKIE = 'XSRF-TOKEN';
const CSRF_HEADER = 'X-XSRF-TOKEN';

/**
 * Reads the CSRF token from its cookie on every call (002 research A-5). The server rotates the token
 * at sign-in, so the value is never cached. Returns null when the cookie is absent.
 */
export function readCsrfToken(): string | null {
  const prefix = `${CSRF_COOKIE}=`;
  const pair = document.cookie.split('; ').find((cookie) => cookie.startsWith(prefix));
  if (pair === undefined) {
    return null;
  }
  const value = pair.slice(prefix.length);
  return value === '' ? null : value;
}

/** The header that every POST and DELETE must carry. Empty when no cookie exists yet. */
export function csrfHeaders(): Record<string, string> {
  const token = readCsrfToken();
  return token === null ? {} : { [CSRF_HEADER]: token };
}

/**
 * Creates an account and signs the browser in. The session cookie is set by the response and is
 * never read by script. Rejects with an {@link AuthError} carrying the server's message.
 */
export async function register(email: string, password: string): Promise<AuthUser> {
  const response = await fetch('/api/auth/register', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      Accept: 'application/json',
      ...csrfHeaders(),
    },
    body: JSON.stringify({ email, password }),
  });
  if (!response.ok) {
    throw new AuthError(await readApiError(response));
  }
  return (await response.json()) as AuthUser;
}

/**
 * Signs in an existing account. A wrong password and an unknown email both reject with
 * `INVALID_CREDENTIALS` and the same message (FR-008). That is not a session expiry, so the form shows
 * the message instead of ending the session.
 */
export async function login(email: string, password: string): Promise<AuthUser> {
  const response = await fetch('/api/auth/login', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      Accept: 'application/json',
      ...csrfHeaders(),
    },
    body: JSON.stringify({ email, password }),
  });
  if (!response.ok) {
    throw new AuthError(await readApiError(response));
  }
  return (await response.json()) as AuthUser;
}

/**
 * Ends the server-side session. Resolves on 204, which the server sends whether or not a session
 * existed. Rejects with an {@link AuthError} if the request itself fails.
 */
export async function logout(): Promise<void> {
  const response = await fetch('/api/auth/logout', {
    method: 'POST',
    headers: { Accept: 'application/json', ...csrfHeaders() },
  });
  if (!response.ok) {
    throw new AuthError(await readApiError(response));
  }
}

/**
 * The signed-in user, or null for a visitor. Used to restore the session after a page reload. It
 * also sets the CSRF cookie, so a visitor's first call is this one.
 */
export async function me(): Promise<AuthUser | null> {
  const response = await fetch('/api/auth/me', { headers: { Accept: 'application/json' } });
  if (response.status === 401) {
    return null;
  }
  if (!response.ok) {
    throw new AuthError(await readApiError(response));
  }
  return (await response.json()) as AuthUser;
}

/** Reads the shared error body. Anything that is not that shape gets a fixed fallback message. */
async function readApiError(response: Response): Promise<ApiError> {
  try {
    const body = (await response.json()) as Partial<ApiError>;
    if (typeof body.code === 'string' && typeof body.message === 'string') {
      return {
        code: body.code as ChatErrorCode,
        message: body.message,
        field: body.field === 'email' || body.field === 'password' ? body.field : undefined,
        retryAfterSeconds: body.retryAfterSeconds,
      };
    }
  } catch {
    // Not JSON: fall through to the fixed message for the status.
  }
  const code: ChatErrorCode =
    response.status === 403 ? 'CSRF_INVALID' : response.status === 429 ? 'RATE_LIMITED' : 'INTERNAL_ERROR';
  return { code, message: FALLBACK_MESSAGES[code] };
}

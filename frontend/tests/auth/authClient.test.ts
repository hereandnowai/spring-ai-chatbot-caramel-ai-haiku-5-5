import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { AuthError, login, logout, me, register } from '../../src/auth/authClient';

/** A JSON response with the given status, as the backend sends it. */
function jsonResponse(status: number, body?: unknown): Response {
  return new Response(body === undefined ? null : JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json' },
  });
}

describe('authClient', () => {
  let fetchMock: ReturnType<typeof vi.fn>;

  beforeEach(() => {
    document.cookie = 'XSRF-TOKEN=test-token-123; path=/';
    fetchMock = vi.fn();
    vi.stubGlobal('fetch', fetchMock);
  });

  afterEach(() => {
    vi.unstubAllGlobals();
    document.cookie = 'XSRF-TOKEN=; path=/; expires=Thu, 01 Jan 1970 00:00:00 GMT';
  });

  it('register POSTs JSON to /api/auth/register with the CSRF header from the cookie', async () => {
    fetchMock.mockResolvedValue(jsonResponse(201, { id: 'u-1', email: 'ana@example.com' }));

    await register('ana@example.com', 'correct-horse-battery-staple-42');

    const [url, init] = fetchMock.mock.calls[0] as [string, RequestInit];
    expect(url).toBe('/api/auth/register');
    expect(init.method).toBe('POST');
    expect(new Headers(init.headers).get('X-XSRF-TOKEN')).toBe('test-token-123');
    expect(new Headers(init.headers).get('Content-Type')).toBe('application/json');
    expect(JSON.parse(init.body as string)).toEqual({
      email: 'ana@example.com',
      password: 'correct-horse-battery-staple-42',
    });
  });

  it('resolves a 201 response to the id and email', async () => {
    fetchMock.mockResolvedValue(jsonResponse(201, { id: 'u-1', email: 'ana@example.com' }));

    await expect(register('ana@example.com', 'correct-horse-battery-staple-42')).resolves.toEqual({
      id: 'u-1',
      email: 'ana@example.com',
    });
  });

  it('rejects a 409 with an AuthError that keeps the server message', async () => {
    const message = "This email address can't be used. Sign in, or contact support if you need help with your password.";
    fetchMock.mockResolvedValue(jsonResponse(409, { code: 'EMAIL_UNAVAILABLE', message }));

    const error = await register('ana@example.com', 'correct-horse-battery-staple-42').catch((e: unknown) => e);

    expect(error).toBeInstanceOf(AuthError);
    expect((error as AuthError).code).toBe('EMAIL_UNAVAILABLE');
    expect((error as AuthError).message).toBe(message);
  });

  it('keeps the field from a 400 validation error', async () => {
    fetchMock.mockResolvedValue(
      jsonResponse(400, {
        code: 'INVALID_REQUEST',
        message: 'Enter a valid email address.',
        field: 'email',
      }),
    );

    const error = await register('not-an-email', 'correct-horse-battery-staple-42').catch((e: unknown) => e);

    expect(error).toBeInstanceOf(AuthError);
    expect((error as AuthError).field).toBe('email');
    expect((error as AuthError).code).toBe('INVALID_REQUEST');
  });

  it('me resolves to null on 401', async () => {
    fetchMock.mockResolvedValue(
      jsonResponse(401, { code: 'UNAUTHENTICATED', message: 'Your session has expired. Please sign in again.' }),
    );

    await expect(me()).resolves.toBeNull();
  });

  it('login POSTs JSON to /api/auth/login with the CSRF header and resolves to the user', async () => {
    fetchMock.mockResolvedValue(jsonResponse(200, { id: 'u-1', email: 'ana@example.com' }));

    await expect(login('ana@example.com', 'correct-horse-battery-staple-42')).resolves.toEqual({
      id: 'u-1',
      email: 'ana@example.com',
    });

    const [url, init] = fetchMock.mock.calls[0] as [string, RequestInit];
    expect(url).toBe('/api/auth/login');
    expect(init.method).toBe('POST');
    expect(new Headers(init.headers).get('X-XSRF-TOKEN')).toBe('test-token-123');
    expect(JSON.parse(init.body as string)).toEqual({
      email: 'ana@example.com',
      password: 'correct-horse-battery-staple-42',
    });
  });

  it('login rejects a 401 with an AuthError carrying INVALID_CREDENTIALS, not a session expiry', async () => {
    const message = 'Email or password is incorrect.';
    fetchMock.mockResolvedValue(jsonResponse(401, { code: 'INVALID_CREDENTIALS', message }));

    const error = await login('ana@example.com', 'wrong-password-value').catch((e: unknown) => e);

    expect(error).toBeInstanceOf(AuthError);
    expect((error as AuthError).code).toBe('INVALID_CREDENTIALS');
    expect((error as AuthError).message).toBe(message);
    expect((error as AuthError).name).toBe('AuthError');
  });

  it('logout POSTs to /api/auth/logout with the CSRF header and resolves on 204', async () => {
    fetchMock.mockResolvedValue(new Response(null, { status: 204 }));

    await expect(logout()).resolves.toBeUndefined();

    const [url, init] = fetchMock.mock.calls[0] as [string, RequestInit];
    expect(url).toBe('/api/auth/logout');
    expect(init.method).toBe('POST');
    expect(new Headers(init.headers).get('X-XSRF-TOKEN')).toBe('test-token-123');
  });
});

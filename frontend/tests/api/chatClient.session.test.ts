import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { ChatApiError, streamChat } from '../../src/api/chatClient';
import { SessionExpiredError } from '../../src/auth/authClient';

const CONVERSATION = '11111111-1111-4111-8111-111111111111';

function json(status: number, body: unknown): Response {
  return new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } });
}

function streamOk(): Response {
  return new Response('event: done\ndata: {}\n\n', {
    status: 200,
    headers: { 'Content-Type': 'text/event-stream' },
  });
}

/** Answers by method and path, in order, so a test can script a 403 followed by a retry. */
function scriptedFetch(routes: Record<string, Array<() => Response>>) {
  return vi.fn(async (url: string, init?: RequestInit) => {
    const key = `${init?.method ?? 'GET'} ${url}`;
    const queue = routes[key];
    if (queue === undefined || queue.length === 0) {
      throw new Error(`unexpected request: ${key}`);
    }
    return queue.shift()!();
  });
}

describe('chatClient session handling (002 A-18, FR-015)', () => {
  beforeEach(() => {
    document.cookie = 'XSRF-TOKEN=token-1; path=/';
  });

  afterEach(() => {
    vi.unstubAllGlobals();
    document.cookie = 'XSRF-TOKEN=; path=/; expires=Thu, 01 Jan 1970 00:00:00 GMT';
  });

  it('a 401 from POST /api/chat rejects with SessionExpiredError before any stream starts', async () => {
    const fetchMock = scriptedFetch({
      [`POST /api/chat`]: [() => json(401, { code: 'UNAUTHENTICATED', message: 'Your session has expired.' })],
    });
    vi.stubGlobal('fetch', fetchMock);

    const failure = await streamChat({ conversationId: CONVERSATION, message: 'hi', onEvent: () => {} }).catch(
      (error: unknown) => error,
    );

    expect(failure).toBeInstanceOf(SessionExpiredError);
    expect(fetchMock).toHaveBeenCalledTimes(1);
  });

  it('a 403 CSRF_INVALID calls me() once, then retries the POST once with the refreshed token', async () => {
    const onEvent = vi.fn();
    const fetchMock = scriptedFetch({
      'POST /api/chat': [
        () => json(403, { code: 'CSRF_INVALID', message: 'Something went wrong with your request.' }),
        () => {
          const header = new Headers((fetchMock.mock.calls[2][1] as RequestInit).headers).get('X-XSRF-TOKEN');
          expect(header).toBe('token-2');
          return streamOk();
        },
      ],
      'GET /api/auth/me': [
        () => {
          // The server rotates the CSRF cookie on this response.
          document.cookie = 'XSRF-TOKEN=token-2; path=/';
          return json(200, { id: 'u-1', email: 'ana@example.com' });
        },
      ],
    });
    vi.stubGlobal('fetch', fetchMock);

    await streamChat({ conversationId: CONVERSATION, message: 'hi', onEvent });

    const urls = fetchMock.mock.calls.map(([url, init]) => `${(init as RequestInit | undefined)?.method ?? 'GET'} ${url}`);
    expect(urls).toEqual(['POST /api/chat', 'GET /api/auth/me', 'POST /api/chat']);
    expect(onEvent).toHaveBeenCalledWith({ type: 'done' });
  });

  it('a second 403 CSRF_INVALID after the retry rejects with CSRF_INVALID', async () => {
    const fetchMock = scriptedFetch({
      'POST /api/chat': [
        () => json(403, { code: 'CSRF_INVALID', message: 'Something went wrong with your request.' }),
        () => json(403, { code: 'CSRF_INVALID', message: 'Something went wrong with your request.' }),
      ],
      'GET /api/auth/me': [() => json(200, { id: 'u-1', email: 'ana@example.com' })],
    });
    vi.stubGlobal('fetch', fetchMock);

    const failure = await streamChat({ conversationId: CONVERSATION, message: 'hi', onEvent: () => {} }).catch(
      (error: unknown) => error,
    );

    expect(failure).toBeInstanceOf(ChatApiError);
    expect((failure as ChatApiError).code).toBe('CSRF_INVALID');
    expect(fetchMock.mock.calls.filter(([url]) => url === '/api/auth/me')).toHaveLength(1);
    expect(fetchMock.mock.calls.filter(([url]) => url === '/api/chat')).toHaveLength(2);
  });

  it('a 404 CONVERSATION_NOT_FOUND from POST /api/chat rejects with that code (002 User Story 4)', async () => {
    const fetchMock = scriptedFetch({
      'POST /api/chat': [
        () => json(404, { code: 'CONVERSATION_NOT_FOUND', message: 'This conversation is no longer available. Please start a new chat.' }),
      ],
    });
    vi.stubGlobal('fetch', fetchMock);

    const failure = await streamChat({ conversationId: CONVERSATION, message: 'hi', onEvent: () => {} }).catch(
      (error: unknown) => error,
    );

    expect(failure).toBeInstanceOf(ChatApiError);
    expect((failure as ChatApiError).code).toBe('CONVERSATION_NOT_FOUND');
    expect(fetchMock).toHaveBeenCalledTimes(1);
  });
});

import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { clearConversation, streamChat } from '../../src/api/chatClient';

const CONVERSATION = '11111111-1111-4111-8111-111111111111';

describe('chatClient CSRF header (002 contracts/chat-api-auth-changes.md)', () => {
  let fetchMock: ReturnType<typeof vi.fn>;

  beforeEach(() => {
    document.cookie = 'XSRF-TOKEN=csrf-from-cookie-456; path=/';
    fetchMock = vi.fn().mockResolvedValue(new Response('', { status: 200 }));
    vi.stubGlobal('fetch', fetchMock);
  });

  afterEach(() => {
    vi.unstubAllGlobals();
    document.cookie = 'XSRF-TOKEN=; path=/; expires=Thu, 01 Jan 1970 00:00:00 GMT';
  });

  it('POST /api/chat sends the X-XSRF-TOKEN value read from the cookie', async () => {
    await streamChat({ conversationId: CONVERSATION, message: 'hi', onEvent: () => {} });

    const [url, init] = fetchMock.mock.calls[0] as [string, RequestInit];
    expect(url).toBe('/api/chat');
    expect(init.method).toBe('POST');
    expect(new Headers(init.headers).get('X-XSRF-TOKEN')).toBe('csrf-from-cookie-456');
  });

  it('DELETE /api/chat/{id} sends the X-XSRF-TOKEN value read from the cookie', async () => {
    await clearConversation(CONVERSATION);

    const [url, init] = fetchMock.mock.calls[0] as [string, RequestInit];
    expect(url).toBe(`/api/chat/${CONVERSATION}`);
    expect(init.method).toBe('DELETE');
    expect(new Headers(init.headers).get('X-XSRF-TOKEN')).toBe('csrf-from-cookie-456');
  });
});

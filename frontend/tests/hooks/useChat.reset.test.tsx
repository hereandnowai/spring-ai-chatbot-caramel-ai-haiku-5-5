import { act, renderHook, waitFor } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { clearConversation, streamChat } from '../../src/api/chatClient';
import { useChat } from '../../src/hooks/useChat';

vi.mock('../../src/api/chatClient', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../../src/api/chatClient')>();
  return { ...actual, streamChat: vi.fn(), clearConversation: vi.fn() };
});

describe('useChat.reset (New chat)', () => {
  beforeEach(() => {
    vi.mocked(streamChat).mockReset();
    vi.mocked(clearConversation).mockReset();
    vi.mocked(clearConversation).mockResolvedValue(undefined);
    vi.mocked(streamChat).mockImplementation(async ({ onEvent }) => {
      onEvent({ type: 'token', text: 'an answer' });
      onEvent({ type: 'done' });
    });
  });

  it('clears the transcript, deletes the old conversation, and starts a new id', async () => {
    const { result } = renderHook(() => useChat());
    await act(async () => {
      await result.current.send('first question');
    });
    const oldId = result.current.conversationId;
    expect(result.current.messages).toHaveLength(2);

    act(() => {
      result.current.reset();
    });

    expect(result.current.messages).toHaveLength(0);
    expect(result.current.conversationId).not.toBe(oldId);
    expect(clearConversation).toHaveBeenCalledWith(oldId);
  });

  it('still resets when the server call fails', async () => {
    vi.mocked(clearConversation).mockRejectedValue(new Error('network down'));
    const { result } = renderHook(() => useChat());
    await act(async () => {
      await result.current.send('hello');
    });

    act(() => {
      result.current.reset();
    });

    expect(result.current.messages).toHaveLength(0);
    expect(result.current.phase).toBe('idle');
  });

  it('stops a reply that is still streaming', async () => {
    let capturedSignal: AbortSignal | undefined;
    vi.mocked(streamChat).mockImplementation(({ signal, onEvent }) => {
      capturedSignal = signal;
      onEvent({ type: 'token', text: 'partial' });
      return new Promise<void>((_resolve, reject) => {
        signal?.addEventListener('abort', () => reject(new DOMException('aborted', 'AbortError')));
      });
    });

    const { result } = renderHook(() => useChat());
    act(() => {
      void result.current.send('long question');
    });
    await waitFor(() => expect(result.current.phase).toBe('streaming'));

    act(() => {
      result.current.reset();
    });

    expect(capturedSignal?.aborted).toBe(true);
    await waitFor(() => expect(result.current.phase).toBe('idle'));
    expect(result.current.messages).toHaveLength(0);
  });
});

/**
 * New chat on the wire (002 User Story 4). These tests use the real clearConversation and stub
 * fetch, so they check the DELETE request itself: its method, path, and CSRF header.
 */
describe('useChat.reset (New chat) sends DELETE with the CSRF header (002 User Story 4)', () => {
  beforeEach(async () => {
    const actual = await vi.importActual<typeof import('../../src/api/chatClient')>('../../src/api/chatClient');
    vi.mocked(clearConversation).mockReset();
    vi.mocked(clearConversation).mockImplementation(actual.clearConversation);
    vi.mocked(streamChat).mockReset();
    vi.mocked(streamChat).mockImplementation(async ({ onEvent }) => {
      onEvent({ type: 'token', text: 'an answer' });
      onEvent({ type: 'done' });
    });
    document.cookie = 'XSRF-TOKEN=reset-token; path=/';
  });

  afterEach(() => {
    vi.unstubAllGlobals();
    document.cookie = 'XSRF-TOKEN=; path=/; expires=Thu, 01 Jan 1970 00:00:00 GMT';
  });

  it('sends DELETE for the old conversation with the CSRF header, then starts a new id', async () => {
    const fetchMock = vi.fn(async () => new Response(null, { status: 204 }));
    vi.stubGlobal('fetch', fetchMock);
    const { result } = renderHook(() => useChat());
    await act(async () => {
      await result.current.send('first question');
    });
    const oldId = result.current.conversationId;

    act(() => {
      result.current.reset();
    });

    await waitFor(() => expect(fetchMock).toHaveBeenCalledTimes(1));
    const [url, init] = fetchMock.mock.calls[0] as unknown as [string, RequestInit];
    expect(url).toBe(`/api/chat/${oldId}`);
    expect(init.method).toBe('DELETE');
    expect(new Headers(init.headers).get('X-XSRF-TOKEN')).toBe('reset-token');
    expect(result.current.conversationId).not.toBe(oldId);
  });

  it('ignores a 404 from DELETE: the new chat is empty and no error is shown', async () => {
    const fetchMock = vi.fn(
      async () =>
        new Response(JSON.stringify({ code: 'CONVERSATION_NOT_FOUND', message: 'This conversation is no longer available. Please start a new chat.' }), {
          status: 404,
          headers: { 'Content-Type': 'application/json' },
        }),
    );
    vi.stubGlobal('fetch', fetchMock);
    const { result } = renderHook(() => useChat());
    await act(async () => {
      await result.current.send('first question');
    });
    const oldId = result.current.conversationId;

    act(() => {
      result.current.reset();
    });

    await waitFor(() => expect(fetchMock).toHaveBeenCalledTimes(1));
    expect(result.current.messages).toHaveLength(0);
    expect(result.current.phase).toBe('idle');
    expect(result.current.sessionExpired).toBe(false);
    expect(result.current.conversationId).not.toBe(oldId);
  });
});

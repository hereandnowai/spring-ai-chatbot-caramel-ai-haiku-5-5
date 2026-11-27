import { act, renderHook, waitFor } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { clearConversation, streamChat } from '../../src/api/chatClient';
import { useChat } from '../../src/hooks/useChat';

vi.mock('../../src/api/chatClient', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../../src/api/chatClient')>();
  return { ...actual, streamChat: vi.fn(), clearConversation: vi.fn() };
});

describe('useChat thinking failures (stopped state)', () => {
  beforeEach(() => {
    vi.mocked(streamChat).mockReset();
    vi.mocked(clearConversation).mockReset();
    vi.mocked(clearConversation).mockResolvedValue(undefined);
  });

  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it('stopped: a failure while thinking streams keeps the reasoning and marks it Stopped', async () => {
    vi.mocked(streamChat).mockImplementation(async ({ onEvent }) => {
      onEvent({ type: 'thinking', text: 'Checking the limit.' });
      onEvent({ type: 'error', code: 'TIMEOUT', message: 'The reply took too long. Please try again.' });
    });

    const { result } = renderHook(() => useChat());
    await act(async () => {
      await result.current.send('why 429?');
    });

    const reply = result.current.messages[1];
    expect(reply?.thinking).toBe('Checking the limit.');
    expect(reply?.thinkingStatus).toBe('stopped');
    expect(reply?.status).toBe('failed');
    expect(reply?.error?.code).toBe('TIMEOUT');
  });

  it('stopped: a failure after the first token marks the thinking Stopped, not done', async () => {
    vi.mocked(streamChat).mockImplementation(async ({ onEvent }) => {
      onEvent({ type: 'thinking', text: 'Checking the limit.' });
      onEvent({ type: 'token', text: 'A 429 means ' });
      onEvent({ type: 'error', code: 'PROVIDER_UNAVAILABLE', message: 'The assistant is temporarily unavailable.' });
    });

    const { result } = renderHook(() => useChat());
    await act(async () => {
      await result.current.send('why 429?');
    });

    const reply = result.current.messages[1];
    expect(reply?.status).toBe('interrupted');
    expect(reply?.content).toBe('A 429 means ');
    expect(reply?.thinkingStatus).toBe('stopped');
  });

  it('stopped: a stream that ends with neither done nor error marks the thinking Stopped', async () => {
    vi.mocked(streamChat).mockImplementation(async ({ onEvent }) => {
      onEvent({ type: 'thinking', text: 'Checking the limit.' });
      // The body ends here, with no terminal event.
    });

    const { result } = renderHook(() => useChat());
    await act(async () => {
      await result.current.send('why 429?');
    });

    expect(result.current.messages[1]?.thinkingStatus).toBe('stopped');
    expect(result.current.messages[1]?.thinking).toBe('Checking the limit.');
  });

  it('stopped: a user abort during thinking marks the thinking Stopped', async () => {
    // The hook owns the AbortController. Capture it so the test can abort the way a stop does.
    const RealAbortController = AbortController;
    let controllerRef: AbortController | undefined;
    vi.stubGlobal(
      'AbortController',
      class extends RealAbortController {
        constructor() {
          super();
          controllerRef = this;
        }
      },
    );

    vi.mocked(streamChat).mockImplementation(({ onEvent, signal }) => {
      onEvent({ type: 'thinking', text: 'Checking the limit.' });
      return new Promise<void>((_resolve, reject) => {
        signal?.addEventListener('abort', () => reject(new DOMException('aborted', 'AbortError')));
      });
    });

    const { result } = renderHook(() => useChat());
    act(() => {
      void result.current.send('why 429?');
    });
    await waitFor(() => {
      expect(result.current.messages[1]?.thinkingStatus).toBe('streaming');
    });

    act(() => {
      controllerRef?.abort();
    });

    await waitFor(() => {
      expect(result.current.messages[1]?.status).toBe('interrupted');
    });
    expect(result.current.messages[1]?.thinkingStatus).toBe('stopped');
    expect(result.current.messages[1]?.thinking).toBe('Checking the limit.');
  });

  it('retry: clears the thinking and the content, resends the question, and does not duplicate it', async () => {
    vi.mocked(streamChat)
      .mockImplementationOnce(async ({ onEvent }) => {
        onEvent({ type: 'thinking', text: 'Checking the limit.' });
        onEvent({ type: 'error', code: 'TIMEOUT', message: 'The reply took too long. Please try again.' });
      })
      .mockImplementationOnce(() => new Promise<void>(() => {})); // the retry stays in progress

    const { result } = renderHook(() => useChat());
    await act(async () => {
      await result.current.send('why 429?');
    });
    const failedReplyId = result.current.messages[1]!.id;
    expect(result.current.messages[1]?.thinkingStatus).toBe('stopped');

    await act(async () => {
      void result.current.retry(failedReplyId);
    });

    const reply = result.current.messages[1];
    expect(reply?.thinking).toBeUndefined();
    expect(reply?.thinkingStatus).toBeUndefined();
    expect(reply?.thinkingStartedAt).toBeUndefined();
    expect(reply?.thinkingEndedAt).toBeUndefined();
    expect(reply?.content).toBe('');
    expect(reply?.status).toBe('streaming');

    // The question is resent as it was, and the transcript still has one copy of it.
    expect(vi.mocked(streamChat).mock.calls[1]?.[0].message).toBe('why 429?');
    expect(result.current.messages.filter((m) => m.role === 'user')).toHaveLength(1);
    expect(result.current.messages).toHaveLength(2);
  });

  it('new chat: a thinking event that arrives after the reset is ignored', async () => {
    type StreamArgs = Parameters<typeof streamChat>[0];
    let deliver: StreamArgs['onEvent'] | undefined;
    vi.mocked(streamChat).mockImplementation(({ onEvent }) => {
      deliver = onEvent;
      return new Promise<void>(() => {}); // the old stream stays open
    });

    const { result } = renderHook(() => useChat());
    act(() => {
      void result.current.send('why 429?');
    });
    await waitFor(() => {
      expect(result.current.messages).toHaveLength(2);
    });
    act(() => {
      deliver?.({ type: 'thinking', text: 'Checking the limit.' });
    });

    act(() => {
      result.current.reset();
    });
    expect(result.current.messages).toEqual([]);

    // The old stream keeps delivering after New chat. Its events must not change the empty screen.
    act(() => {
      deliver?.({ type: 'thinking', text: 'Late thought.' });
      deliver?.({ type: 'token', text: 'Late answer.' });
    });
    expect(result.current.messages).toEqual([]);
    expect(result.current.phase).toBe('idle');
  });
});

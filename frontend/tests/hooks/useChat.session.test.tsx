import { act, renderHook } from '@testing-library/react';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { streamChat } from '../../src/api/chatClient';
import { SessionExpiredError } from '../../src/auth/authClient';
import { useChat } from '../../src/hooks/useChat';

vi.mock('../../src/api/chatClient', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../../src/api/chatClient')>();
  return { ...actual, streamChat: vi.fn() };
});

describe('useChat session identity', () => {
  beforeEach(() => {
    vi.mocked(streamChat).mockReset();
    vi.mocked(streamChat).mockImplementation(async ({ onEvent }) => {
      onEvent({ type: 'token', text: 'ok' });
      onEvent({ type: 'done' });
    });
  });

  it('sends the same conversationId on every turn of one session', async () => {
    const { result } = renderHook(() => useChat());

    await act(async () => {
      await result.current.send('first question');
    });
    await act(async () => {
      await result.current.send('follow-up');
    });

    const ids = vi.mocked(streamChat).mock.calls.map(([args]) => args.conversationId);
    expect(ids).toHaveLength(2);
    expect(ids[0]).toBe(ids[1]);
    expect(ids[0]).toBe(result.current.conversationId);
  });

  it('gives a new hook instance (a new page session) a different conversationId', () => {
    const first = renderHook(() => useChat());
    const second = renderHook(() => useChat());

    expect(first.result.current.conversationId).not.toBe(second.result.current.conversationId);
    expect(first.result.current.conversationId).toMatch(
      /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/,
    );
  });
});

describe('useChat when the session expires (002 FR-015, A-18)', () => {
  beforeEach(() => {
    vi.mocked(streamChat).mockReset();
  });

  it('a SessionExpiredError sets sessionExpired, keeps the transcript, and restores the unsent text as draft', async () => {
    const { result } = renderHook(() => useChat());
    vi.mocked(streamChat).mockImplementationOnce(async ({ onEvent }) => {
      onEvent({ type: 'token', text: 'Earlier answer.' });
      onEvent({ type: 'done' });
    });
    await act(async () => {
      await result.current.send('first question');
    });

    vi.mocked(streamChat).mockRejectedValueOnce(new SessionExpiredError());
    await act(async () => {
      await result.current.send('follow-up');
    });

    expect(result.current.sessionExpired).toBe(true);
    expect(result.current.draft).toBe('follow-up');
    const texts = result.current.messages.map((m) => m.content);
    expect(texts).toEqual(['first question', 'Earlier answer.', 'follow-up', '']);
    expect(result.current.messages[3]).toMatchObject({ role: 'assistant', status: 'failed' });
  });

  it('after the user signs in again, sessionExpired clears and retry resends the message', async () => {
    const { result } = renderHook(() => useChat());
    vi.mocked(streamChat).mockRejectedValueOnce(new SessionExpiredError());
    await act(async () => {
      await result.current.send('follow-up');
    });
    const failedReplyId = result.current.messages[1].id;

    act(() => result.current.resumeSession());
    expect(result.current.sessionExpired).toBe(false);

    vi.mocked(streamChat).mockImplementationOnce(async ({ onEvent }) => {
      onEvent({ type: 'token', text: 'Here is the answer.' });
      onEvent({ type: 'done' });
    });
    await act(async () => {
      await result.current.retry(failedReplyId);
    });

    expect(vi.mocked(streamChat).mock.calls.at(-1)?.[0].message).toBe('follow-up');
    expect(result.current.messages[1]).toMatchObject({ status: 'complete', content: 'Here is the answer.' });
  });
});

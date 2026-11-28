import { act, renderHook } from '@testing-library/react';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { streamChat } from '../../src/api/chatClient';
import { SessionExpiredError } from '../../src/auth/authClient';
import { useChat } from '../../src/hooks/useChat';

vi.mock('../../src/api/chatClient', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../../src/api/chatClient')>();
  return { ...actual, streamChat: vi.fn() };
});

describe('useChat across account changes (002 A-18, FR-015)', () => {
  beforeEach(() => {
    vi.mocked(streamChat).mockReset();
  });

  it('a different signed-in user clears the transcript, starts a new conversation, and keeps the unsent text as draft', async () => {
    const { result, rerender } = renderHook(({ userId }) => useChat(userId), {
      initialProps: { userId: 'u-1' as string | null },
    });
    vi.mocked(streamChat).mockImplementationOnce(async ({ onEvent }) => {
      onEvent({ type: 'token', text: 'Earlier answer.' });
      onEvent({ type: 'done' });
    });
    await act(async () => {
      await result.current.send('first question');
    });
    const firstConversation = result.current.conversationId;

    vi.mocked(streamChat).mockRejectedValueOnce(new SessionExpiredError());
    await act(async () => {
      await result.current.send('follow-up');
    });

    rerender({ userId: 'u-2' });

    expect(result.current.messages).toEqual([]);
    expect(result.current.conversationId).not.toBe(firstConversation);
    expect(result.current.draft).toBe('follow-up');
    expect(result.current.sessionExpired).toBe(false);
  });

  it('the same user signing in again keeps the transcript and the conversation', async () => {
    const { result, rerender } = renderHook(({ userId }) => useChat(userId), {
      initialProps: { userId: 'u-1' as string | null },
    });
    vi.mocked(streamChat).mockImplementationOnce(async ({ onEvent }) => {
      onEvent({ type: 'token', text: 'Earlier answer.' });
      onEvent({ type: 'done' });
    });
    await act(async () => {
      await result.current.send('first question');
    });
    const conversation = result.current.conversationId;

    rerender({ userId: 'u-1' });

    expect(result.current.messages.map((m) => m.content)).toEqual(['first question', 'Earlier answer.']);
    expect(result.current.conversationId).toBe(conversation);
  });
});

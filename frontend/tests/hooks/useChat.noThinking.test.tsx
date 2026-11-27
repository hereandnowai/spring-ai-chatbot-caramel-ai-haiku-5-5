import { act, renderHook } from '@testing-library/react';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { streamChat } from '../../src/api/chatClient';
import { useChat } from '../../src/hooks/useChat';

vi.mock('../../src/api/chatClient', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../../src/api/chatClient')>();
  return { ...actual, streamChat: vi.fn() };
});

// Regression guard (spec FR-046, SC-011): a reply with no thinking events behaves as it did in 001.
describe('useChat without thinking events', () => {
  beforeEach(() => {
    vi.mocked(streamChat).mockReset();
  });

  it('leaves the assistant message with no thinking fields when only token and done arrive', async () => {
    vi.mocked(streamChat).mockImplementation(async ({ onEvent }) => {
      onEvent({ type: 'token', text: 'Hel' });
      onEvent({ type: 'token', text: 'lo' });
      onEvent({ type: 'done' });
    });

    const { result } = renderHook(() => useChat());
    await act(async () => {
      await result.current.send('why 429?');
    });

    const reply = result.current.messages[1];
    expect(reply?.role).toBe('assistant');
    expect(reply?.content).toBe('Hello');
    expect(reply?.status).toBe('complete');
    expect(reply?.thinking).toBeUndefined();
    expect(reply?.thinkingStatus).toBeUndefined();
    expect(reply?.thinkingStartedAt).toBeUndefined();
    expect(reply?.thinkingEndedAt).toBeUndefined();
    expect(result.current.messages).toHaveLength(2);
  });
});

import { act, renderHook, waitFor } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { streamChat } from '../../src/api/chatClient';
import { useChat } from '../../src/hooks/useChat';

vi.mock('../../src/api/chatClient', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../../src/api/chatClient')>();
  return { ...actual, streamChat: vi.fn() };
});

describe('useChat thinking (streaming state)', () => {
  let now: number;

  beforeEach(() => {
    vi.mocked(streamChat).mockReset();
    now = 1_000_000;
    vi.spyOn(Date, 'now').mockImplementation(() => now);
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  it('appends thinking text in arrival order', async () => {
    vi.mocked(streamChat).mockImplementation(async ({ onEvent }) => {
      onEvent({ type: 'thinking', text: 'The customer ' });
      onEvent({ type: 'thinking', text: 'hit a 429.' });
      onEvent({ type: 'token', text: 'Answer.' });
      onEvent({ type: 'done' });
    });

    const { result } = renderHook(() => useChat());
    await act(async () => {
      await result.current.send('why 429?');
    });

    expect(result.current.messages[1]?.thinking).toBe('The customer hit a 429.');
  });

  it('starts the thinking state at the first non-blank thinking text', async () => {
    let release!: () => void;
    const gate = new Promise<void>((resolve) => {
      release = resolve;
    });
    vi.mocked(streamChat).mockImplementation(async ({ onEvent }) => {
      now = 5_000;
      onEvent({ type: 'thinking', text: 'Checking limits.' });
      await gate;
      onEvent({ type: 'token', text: 'Answer.' });
      onEvent({ type: 'done' });
    });

    const { result } = renderHook(() => useChat());
    act(() => {
      void result.current.send('why 429?');
    });

    await waitFor(() => {
      expect(result.current.messages[1]?.thinkingStatus).toBe('streaming');
    });
    expect(result.current.messages[1]?.thinkingStartedAt).toBe(5_000);
    expect(result.current.messages[1]?.thinkingEndedAt).toBeUndefined();

    await act(async () => {
      release();
    });
    await waitFor(() => {
      expect(result.current.messages[1]?.status).toBe('complete');
    });
  });

  it('marks thinking done and records its end time at the first answer token', async () => {
    vi.mocked(streamChat).mockImplementation(async ({ onEvent }) => {
      now = 2_000;
      onEvent({ type: 'thinking', text: 'Reasoning.' });
      now = 9_000;
      onEvent({ type: 'token', text: 'Answer.' });
      onEvent({ type: 'done' });
    });

    const { result } = renderHook(() => useChat());
    await act(async () => {
      await result.current.send('why 429?');
    });

    const reply = result.current.messages[1];
    expect(reply?.thinkingStatus).toBe('done');
    expect(reply?.thinkingStartedAt).toBe(2_000);
    expect(reply?.thinkingEndedAt).toBe(9_000);
  });

  it('leaves no thinking status when the thinking is blank', async () => {
    vi.mocked(streamChat).mockImplementation(async ({ onEvent }) => {
      onEvent({ type: 'thinking', text: '   ' });
      onEvent({ type: 'token', text: 'Answer.' });
      onEvent({ type: 'done' });
    });

    const { result } = renderHook(() => useChat());
    await act(async () => {
      await result.current.send('why 429?');
    });

    const reply = result.current.messages[1];
    expect(reply?.thinkingStatus).toBeUndefined();
    expect(reply?.thinkingStartedAt).toBeUndefined();
    expect(reply?.thinkingEndedAt).toBeUndefined();
  });

  it('appends thinking that arrives after the first token without changing status or timing', async () => {
    vi.mocked(streamChat).mockImplementation(async ({ onEvent }) => {
      now = 2_000;
      onEvent({ type: 'thinking', text: 'First thought.' });
      now = 4_000;
      onEvent({ type: 'token', text: 'Answer part one. ' });
      now = 7_000;
      onEvent({ type: 'thinking', text: ' Late thought.' });
      onEvent({ type: 'token', text: 'Answer part two.' });
      onEvent({ type: 'done' });
    });

    const { result } = renderHook(() => useChat());
    await act(async () => {
      await result.current.send('why 429?');
    });

    const reply = result.current.messages[1];
    expect(reply?.thinking).toBe('First thought. Late thought.');
    expect(reply?.thinkingStatus).toBe('done');
    expect(reply?.thinkingStartedAt).toBe(2_000);
    expect(reply?.thinkingEndedAt).toBe(4_000);
    expect(reply?.content).toBe('Answer part one. Answer part two.');
  });
});

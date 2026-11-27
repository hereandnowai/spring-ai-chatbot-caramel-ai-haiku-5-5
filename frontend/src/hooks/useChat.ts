import { useCallback, useRef, useState } from 'react';
import { ChatApiError, clearConversation, streamChat } from '../api/chatClient';
import { FALLBACK_MESSAGES } from '../api/errorMessages';
import type { ChatFailure, ChatMessage } from '../types/chat';

/** Spec FR-020. The composer enforces the same limit; this guards the hook too. */
export const MAX_MESSAGE_CHARS = 4000;

export type ChatPhase = 'idle' | 'sending' | 'streaming';

/**
 * Owns one chat session: the transcript, the phase, and the conversation id.
 *
 * The conversation id is kept only in memory, so a page reload starts a new conversation
 * (data-model.md; no persistence, Constitution I). New chat replaces it.
 */
export function useChat() {
  // crypto.randomUUID needs a secure context (https or localhost).
  const [conversationId, setConversationId] = useState<string>(() => crypto.randomUUID());
  const [messages, setMessages] = useState<ChatMessage[]>([]);
  const [phase, setPhase] = useState<ChatPhase>('idle');
  // Holds the in-flight request. Its presence also blocks a second send or retry synchronously.
  const inFlight = useRef<AbortController | null>(null);

  const patch = useCallback((id: string, change: (m: ChatMessage) => ChatMessage) => {
    setMessages((prev) => prev.map((m) => (m.id === id ? change(m) : m)));
  }, []);

  /**
   * Streams the reply for `text` into the assistant message `assistantId`. Every outcome ends
   * with the reply marked complete, interrupted, or failed. The user's text is never discarded
   * (spec FR-017).
   */
  const runReply = useCallback(
    async (text: string, assistantId: string) => {
      const controller = new AbortController();
      inFlight.current = controller;
      setPhase('sending');
      let terminated = false;

      const fail = (failure: ChatFailure | undefined, aborted: boolean) => {
        patch(assistantId, (m) => ({
          ...m,
          // A reply that already has text is interrupted; one with no text has failed.
          status: aborted || m.content !== '' ? 'interrupted' : 'failed',
          error: aborted ? undefined : failure,
          // Keep the reasoning received, and mark it Stopped whatever state it was in (spec FR-041).
          ...(m.thinking?.trim() ? { thinkingStatus: 'stopped' as const } : {}),
        }));
      };

      try {
        await streamChat({
          conversationId,
          message: text,
          signal: controller.signal,
          onEvent: (event) => {
            // New chat stopped this stream. Its late events must not touch the screen (spec FR-013).
            if (inFlight.current !== controller) {
              return;
            }
            // Read the clock here, at event time. State updaters can run later, during render.
            const now = Date.now();
            if (event.type === 'token') {
              setPhase('streaming');
              patch(assistantId, (m) => withAnswerText(m, event.text, now));
            } else if (event.type === 'thinking') {
              patch(assistantId, (m) => withThinkingText(m, event.text, now));
            } else if (event.type === 'done') {
              terminated = true;
              patch(assistantId, (m) => ({ ...m, status: 'complete' }));
            } else {
              terminated = true;
              fail({ code: event.code, message: event.message }, false);
            }
          },
        });
        // The body ended without a terminal event: treat it as an interruption (sse-events.md).
        if (!terminated) {
          fail({ code: 'INTERNAL_ERROR', message: FALLBACK_MESSAGES.INTERNAL_ERROR }, false);
        }
      } catch (err) {
        fail(controller.signal.aborted ? undefined : failureFrom(err), controller.signal.aborted);
      } finally {
        // Only the stream that still owns the in-flight slot may release it. A stream stopped by
        // New chat must not clear a newer send's slot.
        if (inFlight.current === controller) {
          inFlight.current = null;
          setPhase('idle');
        }
      }
    },
    [conversationId, patch],
  );

  const send = useCallback(
    async (raw: string) => {
      const text = raw.trim();
      if (text === '' || text.length > MAX_MESSAGE_CHARS || inFlight.current !== null) {
        return;
      }

      const assistantId = crypto.randomUUID();
      setMessages((prev) => [
        ...prev,
        { id: crypto.randomUUID(), role: 'user', content: text, status: 'complete' },
        { id: assistantId, role: 'assistant', content: '', status: 'streaming' },
      ]);
      await runReply(text, assistantId);
    },
    [runReply],
  );

  /**
   * Retries a failed or interrupted reply by resending the question above it. The question is not
   * added again, and the reply starts empty. Because the server restores its memory after a
   * failure, the retry does not duplicate the turn (research R-11).
   */
  const retry = useCallback(
    async (assistantId: string) => {
      if (inFlight.current !== null) {
        return;
      }
      const index = messages.findIndex((m) => m.id === assistantId);
      const reply = messages[index];
      const question = index > 0 ? messages[index - 1] : undefined;
      const retryable = reply?.role === 'assistant' && (reply.status === 'failed' || reply.status === 'interrupted');
      if (!retryable || !question || question.role !== 'user') {
        return;
      }

      // A retry starts the reply from nothing: the reasoning, its timing, and the answer are cleared.
      patch(assistantId, (m) => ({
        ...m,
        content: '',
        status: 'streaming',
        error: undefined,
        thinking: undefined,
        thinkingStatus: undefined,
        thinkingStartedAt: undefined,
        thinkingEndedAt: undefined,
      }));
      await runReply(question.content, assistantId);
    },
    [messages, patch, runReply],
  );

  /**
   * New chat (spec FR-013): stops any reply in progress, clears the server memory for the old
   * conversation (failures are ignored; the server also expires idle conversations), and starts a
   * fresh conversation with an empty transcript.
   */
  const reset = useCallback(() => {
    inFlight.current?.abort();
    // Release the slot now, so a send right after New chat is not blocked by the stopped stream.
    inFlight.current = null;
    void clearConversation(conversationId).catch(() => undefined);
    setConversationId(crypto.randomUUID());
    setMessages([]);
    setPhase('idle');
  }, [conversationId]);

  return { conversationId, messages, phase, send, retry, reset };
}

/** Adds answer text. The first answer token ends the thinking state (data-model.md section 2.3). */
function withAnswerText(m: ChatMessage, text: string, now: number): ChatMessage {
  const next: ChatMessage = { ...m, content: m.content + text };
  if (m.thinkingStatus === 'streaming') {
    return { ...next, thinkingStatus: 'done', thinkingEndedAt: now };
  }
  return next;
}

/**
 * Adds reasoning text in arrival order (contracts/sse-thinking-event.md, client rules 2 and 3).
 * The state moves to `streaming` once, at the first non-blank text before answer text. Later
 * reasoning is appended and changes nothing else (research R-14).
 */
function withThinkingText(m: ChatMessage, text: string, now: number): ChatMessage {
  const thinking = (m.thinking ?? '') + text;
  if (m.thinkingStatus !== undefined || text.trim() === '') {
    return { ...m, thinking };
  }
  if (m.content === '') {
    return { ...m, thinking, thinkingStatus: 'streaming', thinkingStartedAt: now };
  }
  // Reasoning after answer text with no earlier reasoning state. The true start time is unknown,
  // so the bubble is marked done at arrival. It never moves back to streaming (R-14).
  return { ...m, thinking, thinkingStatus: 'done', thinkingStartedAt: now, thinkingEndedAt: now };
}

function failureFrom(err: unknown): ChatFailure {
  if (err instanceof ChatApiError) {
    return { code: err.code, message: err.message, retryAfterSeconds: err.retryAfterSeconds };
  }
  return { code: 'PROVIDER_UNAVAILABLE', message: FALLBACK_MESSAGES.PROVIDER_UNAVAILABLE };
}

# SSE Contract Delta: `thinking` Event

**Base contract**: [001 contracts/sse-events.md](../../001-tech-support-chat/contracts/sse-events.md) | **Plan**: [../plan.md](../plan.md) | **Research**: [../research.md](../research.md)

This document describes only what changes. Everything in the base contract stays in force. Clients that ignore unknown events keep working unchanged (spec FR-046, SC-015).

## 1. Grammar (replaces the base grammar's `stream` line)

```text
stream       = *( thinking / token ) ( done / error )
thinking     = "event: thinking\n" "data: " JSON-string "\n\n"
token        = "event: token\n"    "data: " JSON-string "\n\n"
done         = "event: done\n"     "data: {}\n\n"
error        = "event: error\n"    "data: " error-object "\n\n"
error-object = { "code": ChatErrorCode, "message": string }
```

The base contract's `token`, `done`, and `error` definitions are unchanged.

## 2. The `thinking` event

- `data` is a **JSON string**, encoded the same way as `token` (base contract, "Token encoding"). A chunk of reasoning can contain newlines, quotes, or Markdown, and it is escaped the same way.
- It carries reasoning text only. It never carries answer text (spec FR-021, FR-033).
- Chunks arrive in order, and the client appends them in arrival order (spec FR-022).
- A chunk is never empty. Blank chunks are not sent (spec FR-022).
- `thinking` events can appear **before and after** `token` events. Reasoning that arrives after answer text has started is still sent as `thinking` (spec FR-031). The client does not change its bubble state for it.
- No `thinking` event follows a terminal event.

## 3. Ordering across the stream

| Position | Allowed events |
|---|---|
| Before any answer text | `thinking` (any number), then `token` |
| After answer text starts | `token` and `thinking` may interleave |
| Terminal | exactly one `done` or `error`, after which the server closes the stream |

A reply that contains `thinking` events but **no** `token` event ends with `error` (`INTERNAL_ERROR`), never with `done` (spec FR-047). The `error` message is the existing `INTERNAL_ERROR` text.

## 4. Example

```text
event: thinking
data: "The customer gets 429 after a burst. "

event: thinking
data: "Check the per-minute limit first.\n"

event: token
data: "A 429 means you hit a rate limit. "

event: token
data: "Slow down and retry with backoff."

event: done
data: {}

```

Failure after reasoning, before any answer text:

```text
event: thinking
data: "The customer gets 429 after a burst. "

event: error
data: {"code":"TIMEOUT","message":"The reply took too long. Please try again."}

```

## 5. Failure and timeout semantics

| Situation | Behavior |
|---|---|
| First model part is reasoning | The first-activity timer resets at reasoning (30 s limit). Reasoning counts as the first visible output (spec FR-044). |
| No model part within 30 s | `error` with `TIMEOUT` (base contract, unchanged). |
| Reasoning runs past 60 s in total | `error` with `TIMEOUT`. The 60 s limit covers reasoning (spec FR-044). |
| Provider failure after reasoning | `error` with the base code (`PROVIDER_UNAVAILABLE`, `PROVIDER_RATE_LIMITED`, `INTERNAL_ERROR`), unchanged. |
| Failure before the first event | HTTP error, unchanged (base contract, `ChatController` pre-stream rule). |
| Thinking disabled | No `thinking` event is ever sent (`support.reply.thinking.enabled=false`). The rest of the stream is the base contract. Note: the provider may still reason, so the first `token` can arrive later (research R-6). |

## 6. Server rules (additions)

1. Thought text is never placed in a `token` event, in the stream's final text, or in conversation memory (spec FR-021, FR-032, FR-033).
2. Reasoning is sent only when `support.reply.thinking.enabled=true`. When it is `false`, thought parts are dropped before they reach the stream.
3. Send each `thinking` event as it arrives, with no buffering, the same as `token` (base contract, server rule 1).
4. A reply with no answer text is an `error`, not a `done` (spec FR-047).
5. Never include provider error text, reasoning in an error message, or credentials in any event (base contract, server rule 2).

## 7. Client rules (additions)

1. Decode `thinking` exactly like `token` (JSON string, same parser path). Anything that does not decode is ignored, not shown.
2. Append each decoded string to the reply's thinking text, in arrival order.
3. Never announce thinking text to screen readers. The thinking region is `aria-live="off"` (spec FR-028, constitution Principle IV).
4. An event named `thinking` from an older server, or an unknown name, is ignored (base contract, client rule 3).
5. A stream that ends without `done` or `error` is an interruption. The thinking bubble becomes "Stopped" (spec FR-041).

## 8. Compatibility

| Client | Behavior |
|---|---|
| Client from before this feature | Ignores `thinking` (unknown event name). It shows the answer as before (spec FR-046). |
| This feature's client, server with thinking disabled | No `thinking` events. The bubble never renders. |
| This feature's client, server with thinking enabled | Shows the thinking bubble above the answer. |

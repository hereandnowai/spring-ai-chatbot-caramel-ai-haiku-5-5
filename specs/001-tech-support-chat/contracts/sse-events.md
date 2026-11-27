# SSE Event Contract: `POST /api/chat`

**Plan**: [../plan.md](../plan.md) | **OpenAPI**: [chat-api.openapi.yaml](chat-api.openapi.yaml)

A successful `POST /api/chat` returns `200` with `Content-Type: text/event-stream`. The body is a
sequence of events. Errors detected before the stream starts use HTTP status codes instead (see the
OpenAPI file). Errors after the first byte arrive as an `error` event, because the status line has
already been sent.

## Event grammar

```text
stream     = *( thinking / token ) ( done / error )
thinking   = "event: thinking\n"  "data: " JSON-string "\n\n"
token      = "event: token\n"  "data: " JSON-string "\n\n"
done       = "event: done\n"   "data: {}\n\n"
error      = "event: error\n"  "data: " error-object "\n\n"
error-object = { "code": ChatErrorCode, "message": string }
```

Exactly one terminal event (`done` or `error`) ends every stream. After a terminal event the server
closes the connection. A stream that ends without a terminal event (a dropped connection) MUST be
treated by the client as an interruption.

## Events

### `token`

- `data` is a **JSON string**, for example `"Hello"` or `"line one\nline two"`.
- Parsing the JSON, rather than splitting on newlines, keeps newlines inside model output from
  breaking SSE framing.
- The client appends each decoded string to the assistant message, in arrival order.
- A chunk may be any length. It is not guaranteed to be a whole word.

### `thinking`

Defined in [specs/003-thinking-answer-bubbles/contracts/sse-thinking-event.md](../../003-thinking-answer-bubbles/contracts/sse-thinking-event.md).
It carries the model's reasoning, never answer text.

- `data` is a **JSON string**, encoded like `token`.
- It is never placed in a `token` event. Chunks are appended in arrival order.
- Blank chunks are not sent. A `thinking` event can appear before and after `token` events.
- It is sent only when `support.reply.thinking.enabled` is `true`.
- A reply with `thinking` but no `token` ends with `error` (`INTERNAL_ERROR`), never `done`.

### `done`

- `data` is `{}`. The reply is complete.

### `error`

- `data` is `{ "code": "...", "message": "..." }`. Codes are listed in
  [chat-api.openapi.yaml](chat-api.openapi.yaml).
- `message` is fixed, user-safe text suitable for direct display.
- Any `token` events already received stay visible and are marked incomplete (see
  [../data-model.md](../data-model.md)).

## Example

```text
event: token
data: "A 429 means "

event: token
data: "you hit a rate limit."

event: done
data: {}

```

Failure after partial output:

```text
event: token
data: "A 429 means "

event: error
data: {"code":"TIMEOUT","message":"The reply took too long. Please try again."}

```

## Client rules

1. Read the body with `fetch` and `response.body.getReader()`. `EventSource` cannot send a POST body.
2. Buffer partial chunks and split events on a blank line (`\n\n`). Accept `\r\n` as well.
3. Ignore unknown event names and SSE comment lines (those starting with `:`), so keep-alives and
   later additions are safe.
4. Do not retry automatically. Retry is a user action (FR-017).
5. Abort with `AbortController` on New chat and on unmount.
6. Decode `thinking` exactly like `token` (JSON string). Data that does not decode is ignored, not shown.
7. Never announce thinking text to screen readers. The thinking region is `aria-live="off"` (003 spec FR-028).
8. A stream that ends without `done` or `error` is an interruption. A thinking bubble that has text is marked "Stopped" (003 spec FR-041).

## Server rules

1. Send each model chunk as soon as it arrives, with no buffering, so the first token meets the
   2-second target.
2. Never include provider error text, stack traces, request payloads, or credentials in any event.
3. Enforce the 30-second first-token timeout and the 60-second overall deadline, and report either as `TIMEOUT`.
4. On any failure, leave the conversation's memory as it was before the turn. Memory is written only after a reply completes normally, so a failed turn writes nothing (003 research R-8).
5. Never place reasoning in a `token` event, in the final answer text, or in memory. Drop reasoning when `support.reply.thinking.enabled` is `false`, before it reaches the stream (003 contract, server rules 1 to 3).
6. A reply with reasoning and no answer text ends with `error` (`INTERNAL_ERROR`), never `done` (003 spec FR-047).

# Data Model: Thinking and Answer Bubbles

**Feature**: [spec.md](spec.md) | **Research**: [research.md](research.md) | **Extends**: [001 data-model.md](../001-tech-support-chat/data-model.md)

This feature adds one event, one setting pair, and a few optional fields on the browser message. It adds no stored data. Reasoning is never persisted (spec Key Entities, FR-032, out of scope 004).

## 1. Backend

### 1.1 `ChatEvent` (sealed, `chat` package)

| Variant | Fields | Source | Maps to SSE |
|---|---|---|---|
| `Token` | `text: String` (non-empty) | answer part (`isThought` not true) | `token` |
| `Thinking` **(new)** | `text: String` (non-empty) | thought part (`isThought` true), only when thinking is enabled | `thinking` |
| `Done` | none | normal completion with at least one answer part (R-10) | `done` |
| `Failed` | `failure: ChatFailure` | any failure, or a reply with no answer text | `error` |

Rules:
- `Thinking` and `Token` are never merged, reordered within a source, or converted into each other (FR-021).
- Empty text is never emitted as an event (spec FR-022, edge case "empty thinking stream").
- Exactly one terminal event (`Done` or `Failed`) ends the stream. Nothing follows it.

### 1.2 `SupportProperties.Reply` (config, `config` package)

Existing fields `firstTokenTimeout` (30 s), `deadline` (60 s) are unchanged in meaning. Addition:

| Field | Type | Default | Property key | Rule |
|---|---|---|---|---|
| `thinking.enabled` | `boolean` | `true` | `support.reply.thinking.enabled` | `false` sends `includeThoughts(false)` per request and drops thought parts server-side (R-6) |
| `thinking.mode` | `Mode` enum `NATIVE` \| `TAGS` | `NATIVE` | `support.reply.thinking.mode` | `TAGS` fails at startup until the tags classifier exists (R-9) |

Related, not a new record: `spring.ai.google.genai.chat.max-output-tokens` changes from `1024` to `2048` (R-3). `spring.ai.google.genai.chat.include-thoughts` is **not** set in properties; thinking is requested per request so the setting above controls it.

### 1.3 Reply (one customer turn, server side)

A reply is one `ChatService.stream` subscription.

| State | Meaning | Memory effect |
|---|---|---|
| `streaming` | parts arriving | none |
| `complete` | normal end, at least one answer part | write user message + answer text |
| `failed` | provider, timeout, or empty-answer failure | none |
| `cancelled` | New chat or client disconnect disposed the subscription | none |

Transitions: `streaming → complete` (when the upstream completes and the answer is non-empty); `streaming → failed` (any error, deadline, first-activity timeout, or upstream completion with no answer text); `streaming → cancelled` (dispose).

### 1.4 Conversation memory (Spring AI `ChatMemory`, in process)

Holds only customer and answer messages. Per completed turn, exactly two entries:

| Entry | Type | Content |
|---|---|---|
| user | `UserMessage` | the customer's message text |
| assistant | `AssistantMessage` | the concatenation of answer text (non-thought parts) of that reply |

Invariants (spec FR-032, FR-033, SC-010):
- No entry ever contains thought text.
- No entry is written for a failed or cancelled reply, so a retry does not duplicate the turn.
- The window is `support.memory.max-messages` (40), unchanged. Thinking adds no entries.

## 2. Frontend (browser state, not stored)

### 2.1 `ChatEvent` (`types/chat.ts`)

Adds `{ type: 'thinking'; text: string }` to the union. Existing `token`, `done`, `error` unchanged.

### 2.2 `ChatMessage` (`types/chat.ts`)

Existing fields unchanged. Optional additions, present only on assistant messages:

| Field | Type | Set by |
|---|---|---|
| `thinking` | `string \| undefined` | `thinking` events, appended in arrival order |
| `thinkingStatus` | `'streaming' \| 'done' \| 'stopped' \| undefined` | first non-blank thinking → `streaming`; first `token` → `done`; any failure or abort while the bubble exists → `stopped` |
| `thinkingStartedAt` | `number \| undefined` (epoch ms) | first non-blank thinking text |
| `thinkingEndedAt` | `number \| undefined` (epoch ms) | first `token` event |

### 2.3 Thinking bubble state machine

```text
(absent) --non-blank thinking--> streaming --first token--> done
streaming --failure/abort--> stopped
done --failure/abort--> stopped        (spec FR-041 / US4 scenario 2)
stopped, done --retry--> (absent)      (retry clears thinking, FR-042)
```

Rules:
- The bubble is **rendered** only when `thinking.trim() !== ''` (spec US2 scenario 3). A blank-only stream leaves no visible bubble, although the field may hold whitespace.
- Reasoning that arrives after `done` is appended and does not change status or timing (FR-031). The state never goes back to `streaming`.
- `thinkingEndedAt` is set once, at the first token.

### 2.4 Label derivation (pure function, unit-tested)

| `thinkingStatus` | Label |
|---|---|
| `streaming` | `Thinking...` |
| `done` | `Thought for 1 second` when N = 1, otherwise `Thought for N seconds`, where N = `max(1, round((endedAt − startedAt) / 1000))` |
| `stopped` | `Stopped` |

### 2.5 Expanded state (derived, not persisted)

`expanded = userToggle ?? (status === 'streaming')`. `userToggle` is `null` until the customer toggles, and is reset to `null` whenever status leaves `streaming` (spec FR-026: auto-collapse at answer start, customer may toggle at any time).

## 3. Validation summary

| Rule | Where enforced | Spec |
|---|---|---|
| Thinking never in `token` or memory | backend classifier and service | FR-021, FR-032, FR-033 |
| No empty events | backend (`text.isEmpty()` skipped) | FR-022 |
| No answer text → failed | backend service (R-10) | FR-047 |
| Whitespace-only thinking → no bubble | frontend render check | US2 scenario 3 |
| Thinking is plain text | frontend renders as text node, not Markdown | FR-030 |
| Answers are Markdown without raw HTML | `MarkdownContent` + `rawHtmlAsText` (R-11) | FR-035, FR-038 |

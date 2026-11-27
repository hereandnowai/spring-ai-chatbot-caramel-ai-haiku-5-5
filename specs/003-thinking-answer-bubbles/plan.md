# Implementation Plan: Thinking and Answer Bubbles

**Branch**: `003-thinking-answer-bubbles` (planning only; no branch created) | **Date**: 2026-11-28 | **Spec**: [spec.md](spec.md)

**Input**: [spec.md](spec.md), constitution v2.1.0, `CLAUDE.md`, [001 plan](../001-tech-support-chat/plan.md), [001 research](../001-tech-support-chat/research.md), [001 contracts](../001-tech-support-chat/contracts/sse-events.md), and the current code.

## Summary

Show the model's reasoning ("thinking") in its own collapsible bubble above the answer, and render the answer as safe Markdown. The backend streams reasoning as a separate `thinking` SSE event, never mixed into `token` events, and never written to chat memory. The browser shows it in a bubble that expands while it streams and collapses when the answer starts.

**The research spike (R-1, `ThinkingSmokeIT`, live) settled the route.** Gemma on AI Studio returns thought parts when thoughts are requested, so the **native** path is used. The tags fallback is not built; its seam is reserved.

The spike also changed three things the brief assumed:

1. **`max-output-tokens` must rise to 2048.** At 1024 with thinking on, a long answer was cut to 20 tokens after 1000 thought tokens (research R-3). Thought tokens count toward the cap.
2. **Disabling thinking does not stop Gemma from reasoning.** `includeThoughts(false)` (per request or by property) still returned thought parts, and `thinkingBudget` is rejected (400). "Off" is enforced on the server: thought parts are dropped, nothing is sent or stored, but the provider still reasons (research R-6). **This needs a recorded constitution waiver** (see gate table).
3. **The answer starts 12–24 s after the message**, while thinking appears within 2–4 s (research R-2). The 2-second first-output target is not met for the answer in any measured call. This is reported, not hidden.

Technical approach (details in [research.md](research.md)):

- **Backend**: `ChatService` switches from `.stream().content()` to `.stream().chatResponse()`, iterates every `Generation`, and routes on `isThought`. Memory moves out of `MessageChatMemoryAdvisor` into `ChatService`: history is read before the call, and the user message plus the answer text are written only after a normal completion.
- **Seam**: `ReplyPartClassifier` (one interface, one per-reply session) with `NativeReplyPartClassifier` implemented. `support.reply.thinking.mode=tags` fails at startup until a tags classifier exists.
- **Frontend**: `thinking` SSE events decoded like `token`; a `ThinkingBubble` with an accessible toggle; `MarkdownContent` built on `react-markdown` and `remark-gfm`, with raw HTML rendered as visible text and no `rehype-raw`.

## Technical Context

**Language/Version**: Java 21 (backend); TypeScript 5.x on Node 22 (frontend). Installed: OpenJDK 21, Node v22.22.2.

**Primary Dependencies**:
- Backend (no new dependencies): Spring Boot 4.1.1, Spring AI 2.0.1 (`spring-ai-starter-model-google-genai`), `google-genai` 1.65.0.
- Frontend (new, pinned with `^` to the current major): `react-markdown` `^10.1.0`, `remark-gfm` `^4.0.1`. Existing: React 19, Vite, Vitest, Testing Library.

**Storage**: none. Memory stays process-local (`MessageWindowChatMemory` over `InMemoryChatMemoryRepository`). Reasoning is not stored anywhere (spec FR-032).

**Testing**:
- Backend: JUnit 5, Spring Boot Test, MockMvc, Reactor `StepVerifier`, Mockito. Live: `ThinkingSmokeIT` (key-gated, manual).
- Frontend: Vitest, React Testing Library, jsdom.

**Target Platform**: Linux server (JVM) plus a static browser bundle.

**Project Type**: web application (backend + frontend), existing layout.

**Performance Goals**:
- First visible output (thinking or answer) within 2 s for 95% of messages (spec SC-009). **Measured 2.0–3.9 s; not met** (research R-2).
- Every reply ends within 60 s, including reasoning (spec FR-044). Measured 33.6 s at about 1,500 output tokens and 44.2 s at about 2,000.

**Constraints**:
- API key backend only, never logged (constitution II).
- Thinking and answers never mixed; thinking never in memory (constitution IV).
- Raw HTML never rendered as HTML (spec FR-038).
- `max-output-tokens=2048` (research R-3).
- Bundle passes `npm run verify:no-secrets`.

**Scale/Scope**: MVP, single instance, as 001.

## Constitution Check

*Gate: must pass before Phase 0 research. Re-checked after Phase 1 design.*

Principle text is from constitution v2.1.0. Governance allows a violation to be **waived in the pull request with a recorded reason**.

| # | Principle / rule | Pre-research | Post-design | How this plan satisfies it, or the open point |
|---|---|---|---|---|
| I | Scope Discipline | PASS | PASS | Thinking and Markdown answers are in scope under constitution v2.1.0 and spec 003. New frontend dependencies are justified in Complexity Tracking. |
| II | Secrets Stay in the Backend | PASS | PASS | No key in code or bundle. The spike writes provider error text only to `backend/target/thinking-spike/`, after the key and key-shaped strings are redacted. A grep over all reports found no key-shaped string. `verify:no-secrets` runs in the build gate. |
| III | Grounded Support Persona | PASS | PASS | `prompts/support-system.st` is **not changed** by this feature, so the two-prompt persona check is not triggered. Thinking is subject to the same guardrails (spec FR-034). The persona contains no secrets. Reasoning may paraphrase the persona; that is acceptable, since it holds only public rules. |
| IV | Resilient, Streamed Provider Calls | PASS | **WAIVER REQUIRED** | Met: SSE streaming; separate `thinking` event (never in `token`); separate bubble with accessible toggle; `aria-live="off"`; no memory writes of thinking; explicit timeouts; error mapping; retry. **Not met, waiver needed: (1) "With it set to false, the chat MUST behave exactly as it did before thinking was added."** Gemma reasons with thinking off (research R-6), so disabled mode's first answer text arrives 12–24 s after sending, not about 2 s. The visible bubble behavior is as before. Waiver text for the PR: "Gemma on AI Studio returns reasoning parts with `includeThoughts` false or unset and rejects `thinkingBudget`; disabled mode therefore hides reasoning server-side but the provider still reasons. Latency to the first answer text is unchanged by this setting. Evidence: research R-1, R-2, R-6 (`ThinkingSmokeIT`)." **(2) "approximately 2 seconds" first visible output (SHOULD):** first visible output is 2.0–3.9 s with thinking on; the answer is 12–24 s. Recorded, not waived silently (research R-2). |
| V | Layered, Configuration-Driven Design | PASS | PASS, with required docs | Controller → service → config layering unchanged. The `ChatClient` loses `MessageChatMemoryAdvisor`; `ChatService` owns memory via `ChatMemory`. Model name stays in properties. **Required before implementation**: `001-prd.md` §8, `specs/001.../contracts/sse-events.md`, and the contract delta are updated (see Required work). |
| VI | Authenticated Access and Account Security | PASS | PASS | This feature does not change auth. Note: the current code has no auth layer yet (002 is not implemented), so the chat endpoints are open as in 001. That gap predates this feature. The 002 tests apply when 002 lands. |
| Tech | Model and integration constraints | PASS | PASS | Model `gemma-4-26b-a4b-it` from properties. `thinking-level` is not used (constitution, validation). `thinking-budget` is not used (rejected for Gemma). The integration path is unchanged from 001. |
| Tech | Provider timeouts in properties | PASS | PASS | Existing `support.provider.timeout`, `first-token-timeout`, `deadline` unchanged. |
| Workflow | Persona changes verified | PASS | PASS | Not triggered: no persona change. |
| Workflow | Pull requests state verification | OPEN | OPEN | The PR must cite the automated gates (quickstart §1) and the live spike reports used for R-1 to R-3 and R-6. |
| Workflow | `CLAUDE.md` updated with commands and architecture | OPEN | OPEN | Required work (below). |

**Gate result**: no unwaivable violation. **One waiver is required** (Principle IV, disabled-mode behavior) and must be recorded in the PR. The constitution's Governance section permits this. The spec's FR-023 wording ("no reasoning is requested from the model") cannot be met with this model and needs the same note. The maintainer decision is listed in [research.md](research.md) ("Decisions needing a maintainer"). Implementation of the enabled path may proceed. Implementation of the disabled path is blocked only on the waiver.

## Phase 0: Research

Complete. See [research.md](research.md):

- R-1: spike, native route chosen (live evidence).
- R-2: latency measured.
- R-3: output cap 2048, with the truncation evidence.
- R-4: model-override pitfall on raw `ChatModel` calls.
- R-5: Spring AI signatures verified against the jars.
- R-6: thinking cannot be disabled through configuration for Gemma.
- R-7: first-activity timeout measured on raw parts.
- R-8: streaming and memory design.
- R-9: `ReplyPartClassifier` seam.
- R-10: empty-answer rule.
- R-11: raw HTML rendered as text.
- R-12: dependency versions.
- R-13 to R-14: frontend timing and interleaving rules.

## Phase 1: Design

Artifacts:
- [data-model.md](data-model.md): backend `ChatEvent`, `SupportProperties.Reply.Thinking`, reply and memory states, browser `ChatMessage` fields and the thinking bubble state machine.
- [contracts/sse-thinking-event.md](contracts/sse-thinking-event.md): the `thinking` event delta (grammar `stream = *(thinking / token) (done / error)`).
- [quickstart.md](quickstart.md): automated gates and manual checks with `./run.sh`, including `SUPPORT_REPLY_THINKING_ENABLED=false`.

### Backend design (file level)

| File | Change |
|---|---|
| `chat/ChatEvent.java` | Add `record Thinking(String text)`. |
| `chat/ReplyPartClassifier.java` (new) | Interface `ReplyPartClassifier.newSession()`; session `accept(Generation) → List<ChatEvent>` and `finish() → List<ChatEvent>`. |
| `chat/NativeReplyPartClassifier.java` (new) | `isThought` true → `Thinking` (dropped when thinking disabled); otherwise `Token`; empty text dropped. |
| `config/ReplyClassifierConfig.java` (new) | Bean selection by `support.reply.thinking.mode`. `TAGS` throws at startup with a message naming the unimplemented mode. |
| `config/SupportProperties.java` | `Reply` gains `Thinking thinking` (`enabled` default `true`, `mode` default `NATIVE`), and enum `Mode { NATIVE, TAGS }`. |
| `config/ChatClientConfig.java` | Remove `MessageChatMemoryAdvisor`. Keep `defaultSystem` only. |
| `chat/ChatService.java` | `stream()` uses `.messages(history).user(message).options(GoogleGenAiChatOptions.builder().includeThoughts(enabled)).stream().chatResponse()`. Iterates `getResults()`. First-activity timer on raw parts (R-7). Empty-answer rule (R-10). Memory write only after normal completion (R-8). Remove `restoreMemory`. Keep `tryBeginTurn`, `attachTurn`, `endTurn` (`doOnTerminate`), `doOnCancel`, and `remove`. |
| `chat/ConversationRegistry.java` | Unchanged. |
| `web/ChatController.java` | `toSse`: `Thinking` → event `thinking`, data JSON string. `switchOnFirst` unchanged: only a first `Failed` is pre-stream. |
| `config/ChatMemoryConfig.java` | Unchanged (window 40). |
| `resources/application.properties` | `max-output-tokens=2048`; `support.reply.thinking.enabled=true`; `support.reply.thinking.mode=native`. No `include-thoughts` property (requested per request). |
| `resources/prompts/support-system.st` | **Unchanged.** |

**Per-request option rule** (research R-4): thinking is set with `options(GoogleGenAiChatOptions.builder().includeThoughts(enabled))` on the `ChatClient` request. Do not add `.model(...)`: the `ChatClient` merges per-request options onto the configured defaults (measured: `model=gemma`). Raw `ChatModel` calls must set `.model(...)`.

### Frontend design (file level)

| File | Change |
|---|---|
| `types/chat.ts` | `ChatEvent` union gains `{type:'thinking'; text}`. `ChatMessage` gains `thinking?`, `thinkingStatus?`, `thinkingStartedAt?`, `thinkingEndedAt?` (data-model §2). |
| `api/sseParser.ts` | `thinking` decodes exactly like `token` (JSON string). Unknown events stay ignored. |
| `hooks/useChat.ts` | `thinking` appends and sets status and start time. First `token` sets `done` and end time. Failure or abort on a bubble that has thinking → `stopped`. Retry clears `thinking`, `thinkingStatus`, timings, and `content`. |
| `components/ThinkingBubble.tsx` (new) | Toggle button with `aria-expanded` and `aria-controls`. Label per data-model §2.4. Region `aria-live="off"`, `max-height` with `overflow:auto`, follows newest text unless the customer scrolled up. Plain text only. |
| `components/MarkdownContent.tsx` (new) | `ReactMarkdown` with `remarkGfm` and the local `rawHtmlAsText` plugin (R-11). No `rehype-raw`. Custom renderers: `a` (http/https/mailto only; `target="_blank" rel="noopener noreferrer"`; others as text), `img` (text, never loaded), `pre` (Copy button, `navigator.clipboard.writeText`, "Copied" status), `table` (scroll wrapper). |
| `components/MessageBubble.tsx` | Assistant: `ThinkingBubble` above the answer when `thinking.trim() !== ''`; answer via `MarkdownContent`. User: plain text, unchanged. Retry and error handling unchanged. |
| `styles.css` | Thinking bubble (muted style, max-height), code block and Copy button, table scroll container. |
| `package.json` | `react-markdown` `^10.1.0`, `remark-gfm` `^4.0.1` in `dependencies`. |
| `api/chatClient.ts`, `components/MessageList.tsx`, `components/ErrorBanner.tsx`, `App.tsx` | Unchanged. |

### Sequencing for implementation (for `/speckit-tasks`)

1. Required docs (Required work) and spec note for FR-023. These are prerequisites under constitution V.
2. Backend core: `ChatEvent`, classifier seam, properties, `ChatClientConfig`, `ChatService`, controller mapping, `application.properties`. Make the existing tests pass with the new memory approach first.
3. Backend new tests: `ChatServiceThinkingTest`, `NativeReplyPartClassifierTest`, `ChatControllerStreamTest` thinking case.
4. Frontend core: types, parser, hook, `ThinkingBubble`, `MarkdownContent`, `MessageBubble`, styles, dependencies.
5. Frontend tests: parser, hook, bubble, markdown, message bubble.
6. Gates: `mvn -B -q test`; `npm test`; `npm run build`; `npm run verify:no-secrets`. Manual quickstart. Live spike re-run optional.

## Test strategy

### Backend unit (new)

- **`chat/ChatServiceThinkingTest`**: a mocked `ChatModel` returns `Flux<ChatResponse>`.
  - Thought and answer generations in the **same** response: event order `Thinking` then `Token` then `Done`.
  - Thought and answer in **separate** responses: same order.
  - Memory after `Done` is exactly `[UserMessage, AssistantMessage(answer text only)]`. The assistant text contains no thought text.
  - A failed turn (provider error after thinking) leaves memory unchanged.
  - Thinking disabled (`support.reply.thinking.enabled=false`): thought parts produce no `Thinking` event, and memory holds the answer only.
  - Reasoning with no answer text ends in `Failed(INTERNAL_ERROR)`, writes no memory, and emits no `Done` (R-10).
  - Blank thinking chunks produce no event.
  - Two turns: the second turn's request contains the first turn's user and answer messages and no thought text (checked on the prompt the mock receives).
- **`chat/NativeReplyPartClassifierTest`**: `isThought` routing, empty skipped, disabled drops thoughts, `finish()` returns no events.
- **`config/SupportPropertiesThinkingTest`**: defaults `enabled=true`, `mode=NATIVE`; `mode=TAGS` fails startup with the named message (`ReplyClassifierConfig`).

### Backend unit (updated to the new memory approach)

- **`chat/ChatServiceStreamTest`**: the fake model returns `ChatResponse`s with `Generation`s. Token order and no buffering still asserted. Advisor removed from the test `ChatClient`.
- **`chat/ChatServiceFailureTest`**: "failed turn leaves memory as it was" now asserts the memory was never written, rather than restored. Timeouts (first-activity, deadline) and cancel stay as they are.
- **`chat/MemoryWindowTest`**: each completed turn adds exactly 2 messages; the first turn survives 12 turns; the window of 40 evicts whole turns.
- **`chat/ConversationIsolationTest`**: two conversation ids keep separate memory under the service-owned writes.
- **`web/ClearConversationTest`, `web/ConversationBusyTest`, `chat/ConversationExpiryTest`**: unchanged expectations; re-run.

### Backend web

- **`web/ChatControllerStreamTest`** (existing plus a new case): `thinking` events produce frames `event: thinking` with a JSON-string `data` line (`"..."`), in order before `token` frames, and the stream ends with `event: done`. Also: a thinking-only reply produces `event: error` with `INTERNAL_ERROR`.
- **`web/StreamingFlushTest`**: re-run; first-visible flush must still arrive before `done`.
- **`web/ApiKeyLeakTest`**: re-run; thinking responses must not contain the key.

### Backend live (manual, key-gated)

- **`live/ThinkingSmokeIT`** (written; spike): methods `recordsThoughtAndAnswerPartsPerCallShape`, `recordsDisabledThinkingShapes`, `recordsPropertyOffShapes`, `recordsAnswerLatencyAndOutputCap`, `recordsLongReplyTotalTime`, `recordsAnswerTailAtBudgets`. These are evidence for research R-1 to R-6; they are not CI gates.
- **`live/ProviderSmokeIT`**: unchanged.

### Frontend (Vitest + Testing Library)

- **`tests/api/sseParser.test.ts`** (extended): `thinking` decodes as a JSON string, like `token`; malformed `thinking` data is ignored; unknown events are ignored; a `thinking` event between two `token` events keeps order.
- **`tests/hooks/useChat.thinking.test.tsx`** (new): thinking events append in order; first token sets `done` and an end time; a failure after thinking sets `stopped` and keeps the text; abort sets `stopped`; a failure after answer text sets `stopped` (not `done`); retry clears thinking and content and does not add the user message again; a reply with thinking and no answer text ends `failed`.
- **`tests/components/ThinkingBubble.test.tsx`** (new): `aria-expanded` is `true` while streaming and `false` after the answer starts; the toggle works with mouse, Enter, and Space; label is "Thinking...", "Thought for N seconds" (singular at 1), or "Stopped"; region has `aria-live="off"`; `aria-controls` points to the region.
- **`tests/components/MarkdownContent.test.tsx`** (new): lists, headings, table, inline code, fenced code block render; Copy button copies the exact code via `navigator.clipboard.writeText` (mocked) and shows "Copied"; links have `target="_blank"` and `rel="noopener noreferrer"`; `javascript:` and other non-web links render as text, not anchors; images render as text; the XSS strings `<img src=x onerror=alert(1)>` and `<script>` render as visible text with no `img` or `script` element in the DOM.
- **`tests/components/MessageBubble.thinking.test.tsx`** (new): no thinking region when thinking is empty or whitespace-only; the thinking bubble renders above the answer; user messages are plain text (Markdown syntax stays literal).
- Existing `tests/hooks/useChat.*.test.tsx` and `tests/components/ErrorBanner.test.tsx`: re-run; update selectors only where the answer wrapper changes from `<p>` to a block container.

## Project Structure

### Documentation (this feature)

```text
specs/003-thinking-answer-bubbles/
├── spec.md
├── plan.md                         # this file
├── research.md                     # Phase 0 (spike R-1, measurements, decisions)
├── data-model.md                   # Phase 1
├── quickstart.md                   # Phase 1 validation guide
├── contracts/
│   └── sse-thinking-event.md       # delta to 001 contracts/sse-events.md
└── checklists/requirements.md
```

### Source (repository root)

```text
backend/src/main/java/ai/caramel/support/
├── chat/
│   ├── ChatEvent.java                  MOD  + Thinking
│   ├── ChatService.java                MOD  chatResponse, memory, classifier, timers
│   ├── ReplyPartClassifier.java        NEW  interface + session
│   ├── NativeReplyPartClassifier.java  NEW  isThought routing
│   └── (ChatFailure, ChatErrorMapper, ConversationRegistry: unchanged)
├── config/
│   ├── ChatClientConfig.java           MOD  remove advisor
│   ├── SupportProperties.java          MOD  Reply.Thinking, Mode
│   └── ReplyClassifierConfig.java      NEW  mode selection, TAGS fails fast
└── web/
    └── ChatController.java             MOD  toSse: thinking

backend/src/main/resources/
├── application.properties              MOD  max-output-tokens=2048; thinking keys
└── prompts/support-system.st           unchanged

backend/src/test/java/ai/caramel/support/
├── TestSettings.java                   MOD  Reply signature
├── chat/ChatServiceThinkingTest.java   NEW
├── chat/NativeReplyPartClassifierTest.java NEW
├── chat/ChatServiceStreamTest.java     MOD  memory approach
├── chat/ChatServiceFailureTest.java    MOD  memory approach
├── chat/MemoryWindowTest.java          MOD
├── chat/ConversationIsolationTest.java MOD
├── config/SupportPropertiesThinkingTest.java NEW
├── live/ThinkingSmokeIT.java           NEW (spike; key-gated)
└── web/ChatControllerStreamTest.java   MOD  thinking case

frontend/
├── package.json                        MOD  react-markdown, remark-gfm
├── src/types/chat.ts                   MOD
├── src/api/sseParser.ts                MOD
├── src/hooks/useChat.ts                MOD
├── src/components/ThinkingBubble.tsx   NEW
├── src/components/MarkdownContent.tsx  NEW
├── src/components/MessageBubble.tsx    MOD
├── src/styles.css                      MOD
└── tests/
    ├── api/sseParser.test.ts           MOD
    ├── hooks/useChat.thinking.test.tsx NEW
    └── components/
        ├── ThinkingBubble.test.tsx     NEW
        ├── MarkdownContent.test.tsx    NEW
        └── MessageBubble.thinking.test.tsx NEW
```

**Structure decision**: unchanged from 001. Layers: `web` (controller), `chat` (service and classifier), `config` (Spring AI beans and properties). The classifier is in `chat` because it encodes service behavior (what is shown and what is remembered), not provider configuration.

## Required work before implementation

These come from the constitution's Principle V and the Governance section. They are not part of this planning pass, because the constitution places them outside this command's write scope.

1. **`001-prd.md` §8** (API draft, repository root): add the `thinking` event and the `support.reply.thinking.enabled` setting. Also `prd.md` §8, which is a duplicate of the same table. Confirm which file is canonical. The constitution names `001-prd.md`; `CLAUDE.md` names `prd.md`.
2. **`specs/001-tech-support-chat/contracts/sse-events.md`**: replace the grammar line with `stream = *(thinking / token) ( done / error )` and add the `thinking` event (content from [contracts/sse-thinking-event.md](contracts/sse-thinking-event.md)).
3. **`specs/001-tech-support-chat/contracts/chat-api.openapi.yaml`**: check it for the same gap (the constitution asks for this check). Add the `thinking` event where the SSE content is described.
4. **`CLAUDE.md`** (architecture notes and API draft): describe the `thinking` event, the memory exclusion, the per-request thinking option, and the model-override rule (research R-4). `CLAUDE.md` must not contradict the constitution.
5. **`spec.md` FR-023** and the clarification on disabled mode: amend to say that reasoning cannot be disabled for this model through configuration (research R-6), or record the waiver in the PR.
6. **Constitution waiver** (Principle IV, disabled-mode latency): record in the PR, with the evidence reference (see gate table).

## Complexity Tracking

| Addition beyond the brief or 001 | Why needed | Simpler alternative rejected because |
|---|---|---|
| `ReplyPartClassifier` seam with a per-reply session (one interface for native and tags) | The brief requires both paths behind one interface and a property. The tags path is a conditional follow-up. | Hard-wiring the native path makes the tags fallback a rewrite. A plain function cannot hold the tag state across chunks. |
| First-activity timer on **raw** parts, not the merged event stream | In disabled mode no thought event reaches the stream, so the first merged event is the answer at 12–24 s, which could fire a false 30 s timeout. The timer on raw parts keeps both modes correct (research R-7). | Keeping the brief's placement is wrong for disabled mode, and this is a deviation from the brief, stated here. |
| `ChatModel` spike test with six methods (`live/ThinkingSmokeIT`) | Gates the route, the cap, and the disabled-mode finding with measured evidence. | Guessing would have set the cap wrong (research R-3). The class is key-gated and never runs in CI. |
| `react-markdown` and `remark-gfm` (new dependencies) | Spec requires formatted tables, lists, and code blocks. Writing a safe Markdown parser by hand is a larger XSS surface. | A custom parser or `marked` with a sanitizer. Both add more risk than two maintained packages. |
| `rawHtmlAsText` remark plugin (local, about 15 lines) | Without `rehype-raw`, raw HTML is dropped rather than shown as text, and spec FR-038 and SC-012 require visible text (research R-11). | Relying on the library's default would make visibility depend on library internals. |
| Server-side empty-answer rule (reasoning without answer is `Failed`) | Spec FR-047. The client cannot see the server's memory or the final text. | Client-only checking would show a successful, empty answer bubble. |

## Decisions needing a maintainer

These are not blockers for the enabled path. They are listed here and in [research.md](research.md) so they are decided explicitly.

1. **Disabled mode and reasoning (R-6)**: recommend accepting the waiver (disabled hides reasoning; latency unchanged).
2. **2-second first-output target (R-2)**: recommend keeping SC-009 as written and reporting it as failing until the model or the provider changes.
3. **Output cap applies to both modes (R-3)**: recommend 2048 for both.
4. **Tags fallback deferred (R-9)**: recommend keeping it deferred unless native fails in live use.

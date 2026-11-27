# Research: Thinking and Answer Bubbles

**Feature**: [spec.md](spec.md) | **Plan**: [plan.md](plan.md) | **Date**: 2026-11-28
**Extends**: [001 research.md](../001-tech-support-chat/research.md) (R-1 to R-18 still hold unless noted here)

Evidence labels, as in 001:

- **Verified (jar)**: checked against the Spring AI 2.0.1 / google-genai 1.65.0 jars in `~/.m2`, with `.claude/skills/spring-ai/scripts/verify-spring-ai.sh` or `javap`.
- **Verified (live)**: measured against the real provider with `backend/src/test/java/ai/caramel/support/live/ThinkingSmokeIT.java`. Raw reports are in `backend/target/thinking-spike/` (git-ignored).
- **Unverified**: not yet measured. Each has a named check.

---

## R-1 (RESEARCH SPIKE, gates the design). Does Gemma return thought parts?

**Decision: route (a), native thoughts.** Gemma returns thought parts when thoughts are requested. The tags fallback is not built in this feature. Its seam and property value are reserved (R-9).

**Evidence (Verified live)**. Spike class: `ThinkingSmokeIT` (six test methods, all skipped without `GOOGLE_API_KEY`). Model reported by the provider: `gemma-4-26b-a4b-it` on every successful call.

| Call shape | Result (live) |
|---|---|
| A. Raw `ChatModel`, per-request `model(gemma)` + `includeThoughts(true)`, budget 1024 or 2048 | Thought parts 19–32 per short-question reply and 20–44 per long reply. Answer parts 9–45. Thought parts arrive first. No 4xx. Some calls returned transient 503 "high demand" (retry-safe, not a design input). |
| B. Raw `ChatModel`, no per-request options | **404** `models/gemini-2.5-flash is no longer available` (the builder default model, see R-4). |
| C. `ChatClient`, per-request `includeThoughts(false)`, no model | Gemma, thought parts 24. |
| D. `ChatClient`, per-request `includeThoughts(false)` + model | Gemma, thought parts 15. |
| E. Raw `ChatModel`, per-request `includeThoughts(false)` + model | Gemma, thought parts 32. |
| H. Property `include-thoughts=false`, no per-request options | Gemma, thought parts 22 and 28. |
| F. Raw, `includeThoughts(false)` + `thinkingBudget(0)` | **400** `Thinking budget is not supported for this model.` |

Consequences, in order of impact:

1. Native route works. Thought parts are flagged `isThought=true` in metadata (the spike counts them that way).
2. **`includeThoughts(false)` does not stop Gemma from returning thought parts.** Five shapes returned thought parts with it off. See R-6.
3. `thinkingBudget` is rejected for this model. Do not set it (the brief allowed it only if Gemma accepted it).

**Phase 2 re-run (T005, outcome A, native)**: `ThinkingSmokeIT#recordsThoughtAndAnswerPartsPerCallShape` was run again during Phase 2 (branch `main`) and passed. Report: `backend/target/thinking-spike/report.txt`. Four of the eight explicit-model calls returned a full reply (`model=gemma-4-26b-a4b-it`, `thoughtParts` 24 to 28, `answerParts` 11 to 21, `finishReason=STOP`). The other four returned transient 503 "high demand" and are retry-safe, not a design input. The route is therefore native. `support.reply.thinking.mode=native` is set in `application.properties`, and the tags tasks (T025 to T031) are skipped.

**Rationale**: thought parts arrive with `includeThoughts(true)`. The spec's route (a) criterion is met.

**Alternatives**: tags fallback (system-prompt `<thinking>` tags, streaming splitter). Not needed: the native route works, and tags would cost prompt tokens and split-tag risk. Kept as a reserved mode (R-9).

---

## R-2. Latency (Verified live)

| Measure | Observed (live, thinking on) | Target |
|---|---|---|
| Time to first visible part (any thought or answer) | **2.0–3.9 s** across the successful thinking-on calls. None was under 2.0 s. | 2 s for 95% (spec SC-009) |
| Time to first **answer** part | **12.0–23.8 s** across six measured calls (short and long questions). | Not a target, but it is what the customer waits for before the answer starts. |
| Total reply time, about 1,500 output tokens (thoughts 465 + answer 1,033) | 33.6 s | 60 s deadline (001 FR-015, spec FR-044) |
| Total reply time, about 2,000 output tokens (thoughts 1,033 + answer 995) | 44.2 s | 60 s deadline |

**Finding**: the thinking bubble shows progress within about 2.5 s, which is the feature's main benefit. The answer itself starts 12–24 s later, because Gemma reasons first (R-6). The SC-009 two-second target is **not met for the first visible output in any measured call** (the closest was 2.01 s). This is a measured risk, not something the plan can fix (the model does the reasoning).

**Decisions**:
- The 2 s target is reported as a measured gap in quickstart. It is not hidden by the design.
- The 60 s deadline is unchanged. The measured margin is 16 s at about 2,000 output tokens.
- The first-activity timer (R-7) is set to 30 s, the 001 value. It must measure from the first **model part** (thought or answer), not the first answer part, or the answer's 12–24 s wait would cut replies (R-7).

---

## R-3. Output-token cap: 1024 truncates a thinking reply; the chosen value is 2048

**Decision: `spring.ai.google.genai.chat.max-output-tokens=2048`** (starting value from the brief, confirmed by measurement). It applies to both enabled and disabled modes (R-6 explains why).

**Evidence (Verified live)**:

- Thought tokens count toward the cap. Provider usage fields: `candidatesTokenCount` (answer), `thoughtsTokenCount` (thinking), and `totalTokenCount` (which includes the prompt, about 390 tokens here).
- At **1024**, seven short-question replies used 751–979 output tokens (thoughts plus answer). None was cut.
- At **1024**, the long-answer request ("complete troubleshooting guide, Python example, table, checklist") used 1000 thought tokens and produced **a 20-token answer that stops mid-sentence** ("...help you troubleshoot and resolve `HTTP 429 Too Many Requests`"). A second long-answer run at 1024 had 927 thought tokens and a 93-token answer. Its total output was 1,020 of 1,024, so it appears to have been cut too (not confirmed by reading its tail).
- **The finish reason is `STOP` on the cut reply.** The provider's finish reason cannot be used to detect truncation. Do not build truncation handling on it.
- At **2048**, the same request completed (answer ending "...applied to your specific model usage."). Two runs used 1,498 and 2,028 output tokens. The 2,028 run is within about 20 tokens of the cap, so headroom is thin.

**Rationale**: 1024 leaves no room for an answer after reasoning. 2048 fits the measured complete answers.

**Alternatives**:
- 3072 or 4096: more headroom, but a longer reply runs into the 60 s deadline (44 s at about 2,000 output tokens). A cut answer is silent. A reply that hits the deadline shows an explicit TIMEOUT error. Raise the cap only if quickstart step 6 shows a truncated 2048 answer.
- Keep 1024 for disabled mode: not possible while Gemma reasons either way (R-6). Disabled replies would be cut too.

**Impact on FR-023 ("behave exactly as before")**: the cap is a ceiling, not a cost. Replies that were complete at 1024 are unchanged. Replies that were cut before now complete. This is a change to disabled mode and is recorded as a decision for the maintainer (plan, "Decisions needing a maintainer").

---

## R-4. Model override pitfall: options built with `GoogleGenAiChatOptions.builder()` and no model

**Finding (Verified live)**: a raw `ChatModel.stream(new Prompt(messages, options))` whose options have no model went to **`gemini-2.5-flash`** (404, "no longer available to new users"). The configured `gemma-4-26b-a4b-it` was ignored. The options builder carries a default model that replaces the property. `ChatClient` does merge per-request options onto the configured defaults: call C (no model) reached Gemma.

**Decision**:
- All chat calls in production go through `ChatClient` (`ChatService`), as today. The per-request thinking option is `GoogleGenAiChatOptions.builder().includeThoughts(enabled)` passed through `ChatClientRequestSpec.options(B extends ChatOptions.Builder<?>)`. **Verified (jar)**: signature is `options(B)`, not `options(ChatOptions)`.
- **Never call `ChatModel` directly with per-request options unless `.model(<configured name>)` is set.** Add a test that asserts this for any raw call in the codebase, or simply avoid raw calls. The smoke test is the only raw caller and it sets the model.
- The model name stays in `application.properties`. It is not duplicated in code (Constitution V).

---

## R-5. Spring AI API surface (Verified jar)

All signatures below were checked against `spring-ai-*-2.0.1.jar`, `google-genai-1.65.0.jar`, and by compiling `ThinkingSmokeIT`.

| API | Signature (2.0.1) | Used for |
|---|---|---|
| `ChatClient.ChatClientRequestSpec.options` | `<B extends ChatOptions.Builder<?>> options(B)` | per-request `includeThoughts` |
| `ChatClient.ChatClientRequestSpec.messages` | `messages(List<Message>)`, `messages(Message...)` | pass memory history before the user message |
| `ChatClient.StreamResponseSpec.chatResponse` | `Flux<ChatResponse> chatResponse()` | replaces `.content()` (R-8) |
| `ChatResponse.getResults` | `List<Generation> getResults()` | iterate every part, not `getResult()` |
| `Generation.getOutput` | `AssistantMessage getOutput()` | text and metadata |
| `AssistantMessage.getMetadata().get("isThought")` | `Boolean`, from `Part.thought()` (skill reasoning-thinking.md; read in the spike) | route thinking |
| `AssistantMessage(String)` | constructor | answer message for memory |
| `AssistantMessage.builder().content(String).properties(Map).build()` | builder | fake thought/answer parts in tests |
| `UserMessage(String)` | constructor | user message for memory |
| `ChatMemory.get / add(String, List<Message>) / clear` | `List<Message> get(String)`, `void add(String, List<Message>)`, `void clear(String)` | memory writes after success |
| `GoogleGenAiChatOptions.Builder.includeThoughts` | `includeThoughts(Boolean)` | enabled/disabled |
| `GoogleGenAiChatOptions.Builder.maxOutputTokens` | `maxOutputTokens(Integer)` | not set per request; property |
| `GoogleGenAiChatOptions.Builder.thinkingBudget` | `thinkingBudget(Integer)` | **not used** (400 for Gemma, R-1) |
| `GoogleGenAiChatOptions.Builder.thinkingLevel` | `thinkingLevel(GoogleGenAiThinkingLevel)` | **not used** (constitution, validation) |
| `ChatResponseMetadata.getUsage().getNativeUsage()` | `Object` (google-genai `GenerateContentResponseUsageMetadata`) | spike only, token counts |

Property keys (**Verified jar**, `verify-spring-ai.sh props spring.ai.google.genai.chat`): `include-thoughts`, `thinking-budget`, `thinking-level`, `max-output-tokens`, `model`, `temperature`.

**Gap**: `AssistantMessage.getMetadata()` key `isThought` is confirmed live but read from the skill's reference and the spike, not a jar constant. The test `ChatServiceThinkingTest` builds the mock with the same key, and the spike is the live proof.

---

## R-6. Disabling thinking cannot stop Gemma reasoning

**Finding (Verified live, shapes C, D, E, H above)**: `includeThoughts(false)`, per request or by property, did not stop Gemma from returning thought parts. `thinkingBudget(0)` is rejected (400). Thought tokens were 455–1,033 in the runs that recorded them. The reply reasons before it answers, so the answer starts 12–24 s in, whether or not thoughts are shown.

Not checked: whether Spring AI sends `includeThoughts=false` in the request body at all. No HTTP trace was taken. The observable result is the same either way: the reasoning happens.

**Consequences**:

- Spec FR-023 says "no reasoning is requested from the model" when thinking is off. **This cannot be met with this model through configuration.** The plan meets the observable part of FR-023: no `thinking` events, no reasoning in the answer, no reasoning in memory, and the same answer-bubble behavior as 001.
- Disabled mode is **not** latency-identical to 001. Its first visible output is the answer, at 12–24 s (R-2), not about 2 s. That breaks "behave exactly as before" for latency. This is a constitution Principle IV question (plan, Constitution check).
- The cap change (R-3) applies to disabled mode too, because disabled replies also reason.

**Decision (for the maintainer, see plan)**:
- Send `includeThoughts(enabled)` per request, as the brief requires. Keep it, because it costs nothing and is the right signal if the provider honors it later.
- Enforce "off" on the server: `NativeReplyPartClassifier` drops thought parts when `support.reply.thinking.enabled=false`. Nothing is forwarded, nothing is stored.
- The two-option resolution (accept the latency, or a different model) is a product decision. Not decided here.

---

## R-7. Timeouts: measure first **activity**, not first **answer**

**Decision**: the first-activity timer (30 s, `support.reply.first-token-timeout`) starts at the call and resets on **any model part** (thought or answer) before classification. The overall deadline (60 s, `support.reply.deadline`) covers the whole reply, including reasoning (spec FR-044).

**Why not the merged event stream**: the brief says to keep the first-token timeout "on the merged event stream". In enabled mode the first merged event is a thought at about 2.5 s, so the two placements behave the same. In disabled mode (R-6) no thought event is emitted to the stream, so the first merged event is the answer at 12–24 s. That would fire the 30 s timer in some replies that are still reasoning normally. Measuring the raw part stream keeps both modes correct and is still the first element of the reply.

**Rule**: the timer covers the first model part of any kind. Operationally: `rawParts.timeout(firstActivity)` before `classify`, then `takeUntilOther(deadline)` on the merged output.

**Measured risk**: the spike never produced an answer after 24 s, so the 30 s timer is not measured to fire. Quickstart step 7 forces a timeout with a short deadline to check the mapping.

---

## R-8. Streaming API switch and memory writes

**Decision**:
- `ChatService` calls `chatClient.prompt().messages(history).user(message).stream().chatResponse()` (no `.content()`, no `MessageChatMemoryAdvisor`).
- For each `ChatResponse`, iterate `getResults()` (**Verified jar**). For each `Generation`, route on `isThought` (R-5).
- Memory: read `chatMemory.get(conversationId)` before the call, pass it with `.messages(history)`, then `.user(message)`. After the stream **completes normally**, write `chatMemory.add(conversationId, List.of(new UserMessage(message), new AssistantMessage(answerText)))`. The answer text is the concatenation of all non-thought parts. Thought parts are never added.
- A failed or cancelled turn writes nothing. The 001 `restoreMemory` logic (R-11) is removed.
- The busy and cancel semantics (`ConversationRegistry`, `tryBeginTurn`, `attachTurn`, `endTurn`, `remove`) are unchanged.

**Rationale**: `.content()` and `MessageChatMemoryAdvisor` aggregate only `getResult()` (the first generation). With thoughts on, thought text leaks into the answer and answer parts are lost (skill reasoning-thinking.md, measured by the spike's 44-part replies).

**Why the restore/rollback code goes**: with the write moved after success, a failed turn never wrote. Keeping a rollback would be dead code.

**Ordering detail**: the memory write runs before the `Done` event, and `endTurn` runs after `Done` (`doOnTerminate`). So the next turn always sees the completed turn in history. Cancel disposes the subscription, so the write cannot run after a New chat.

---

## R-9. One interface for both reply-part paths

**Decision**: `chat/ReplyPartClassifier` with a per-reply session:

- `ReplySession newSession()`: fresh state per reply (required for the tags path; the native path is stateless).
- `ReplySession.accept(Generation) -> List<ChatEvent>` for each part, in arrival order. Empty text yields no event.
- `ReplySession.finish() -> List<ChatEvent>` at normal end (the tags path flushes held text here; the native path returns empty).

**Implemented now**: `NativeReplyPartClassifier` (thought to `Thinking`, answer to `Token`, drop when thinking is disabled).

**Reserved, not implemented**: `mode=tags`. Startup fails fast with a message naming the unimplemented mode, so the property cannot silently do nothing. If a later spike says native fails, the tags path adds `TagReplyPartClassifier` and `ThinkingTagSplitter` (skill reasoning-thinking.md section 4), a prompt addition in `prompts/support-system.st`, and the splitter tests with every split position. This is a conditional task, not part of this plan.

**Selection**: `support.reply.thinking.mode` (`native` default | `tags`), bound to a `Mode` enum on `SupportProperties.Reply.Thinking`.

---

## R-10. Empty-answer rule (spec FR-047, edge case)

**Decision**: the service tracks answer text across the whole reply. If the stream completes normally with **no non-empty answer text**, emit `Failed(INTERNAL_ERROR)` instead of `Done`, and write nothing to memory. This is enforced server-side, because the client only sees events.

**Rationale**: a reply with reasoning and no answer would otherwise look successful, and the answer bubble would be empty.

---

## R-11. Raw HTML must show as text, not disappear

**Finding (Verified by reasoning, to be confirmed by `MarkdownContent.test.tsx`)**: react-markdown without `rehype-raw` does not emit raw HTML nodes. `<img src=x onerror=alert(1)>` and `<script>` could therefore **vanish** rather than appear as visible text. Spec US3 scenario 5 and SC-012 require them to be visible.

**Decision**: a small local remark plugin, `rawHtmlAsText`, converts every `html` node (block and inline) to a `text` node with the same value. It is written by hand over the mdast tree. It does not import `unist-util-visit`, because that package is not a declared dependency here. Result: React escapes the string, so it renders as plain text, and no element is created.

**Also decided**:
- Links: only `http:`, `https:`, `mailto:` become anchors (`target="_blank" rel="noopener noreferrer"`). Any other target renders as plain text. Check the protocol with `new URL()` inside a try/catch.
- Images: not loaded. Rendered as their alt text or source as plain text.
- Code blocks: a Copy button beside the block (`navigator.clipboard.writeText`), with a visible "Copied" status.
- Tables and code: wrapped in a scroll container (spec FR-039).

---

## R-12. New frontend dependencies

**Decision**: `react-markdown` at `^10.1.0` and `remark-gfm` at `^4.0.1`, the current majors on npm as of 2026-11-28 (`npm view`). `react-markdown` 10 requires React 18 or later (this project uses React 19). No `rehype-raw` (spec FR-038, R-11).

**Bundle impact**: unified, micromark, and mdast packages come with react-markdown. Expected increase is modest and is not gated. `npm run build && npm run verify:no-secrets` must pass (spec FR-013 / constitution II).

**Alternatives**: a hand-written Markdown parser (rejected: far more XSS surface); `marked` plus `DOMPurify` (rejected: HTML-string output needs sanitizing, which the React-element approach avoids).

---

## R-13. Thinking timing and display rules (frontend)

- `thinkingStartedAt` = `Date.now()` at the first **non-blank** thinking text. `thinkingEndedAt` = `Date.now()` at the first answer token.
- "Thought for N seconds": N = `max(1, round((endedAt − startedAt) / 1000))`. The singular "Thought for 1 second" when N is 1 (spec FR-025).
- A bubble appears only when `thinking.trim() !== ''` (spec US2 scenario 3).
- A reply whose answer never starts is failed (R-10), so the bubble shows "Stopped".
- Auto-collapse at answer start: expanded state is derived from status unless the customer has toggled. A toggle override is cleared when status leaves `streaming` (spec FR-026).

---

## R-14. Events that come after the answer has started

Spike replies interleave thought and answer parts, so reasoning can arrive after answer text. **Decision**: append it to the thinking bubble. Do not change status, do not change "Thought for N seconds", do not change expanded state (spec FR-031). The client never moves `thinkingStatus` back to `streaming`.

---

## Decisions needing a maintainer (not decided here)

1. **Disabled mode cannot stop reasoning (R-6).** Options: (a) accept: disabled mode hides reasoning, latency stays at 12–24 s to the answer; (b) amend the constitution and FR-023 wording; (c) a different model (constitution amendment). Recommendation: (a) for this feature, with the latency stated in the operator notes. Plan proceeds with (a).
2. **Two-second target not met (R-2).** Measured first visible output 2.0–3.9 s. Recommendation: keep SC-009 as written and report it as failing in the quickstart; decide separately.
3. **`max-output-tokens` changes disabled mode too (R-3).** Recommendation: accept 2048 for both modes.
4. **Tags fallback deferred (R-9).** Recommendation: keep deferred unless native fails in live use.

## Open items carried into tasks

1. Required doc updates before implementation (plan, "Required work"): `001-prd.md` §8, `prd.md` §8 (both exist at the repo root; confirm which is canonical), `specs/001-tech-support-chat/contracts/sse-events.md`, `specs/001-tech-support-chat/contracts/chat-api.openapi.yaml` (constitution asks for a check), `CLAUDE.md` architecture notes.
2. Confirm the `rawHtmlAsText` plugin with `MarkdownContent.test.tsx` (R-11).
3. Keep `ThinkingSmokeIT` as a manual, key-gated spike. Its six methods make about 25 provider calls in total and take a few minutes. Run single methods, not the class.

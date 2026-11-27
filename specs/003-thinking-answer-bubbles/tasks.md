# Tasks: Thinking and Answer Bubbles

**Feature folder**: `specs/003-thinking-answer-bubbles/`
**Input**: `plan.md`, `spec.md`, `research.md`, `data-model.md`, `contracts/sse-thinking-event.md`, `quickstart.md`
**Extends**: `specs/001-tech-support-chat/` (001 requirements stay in force unless this feature changes them)

Mark each task [X] immediately after its Verify command passes. Never mark a task without running its Verify command.

**How to read red-test tasks**: a task whose name starts with "Write the failing test" or "[red]" has a Verify that is expected to FAIL until the named implementation task is done. Mark the red-test task [X] after you have run its Verify and seen the expected failure. Do not mark it [X] if the test passes, because that means the test does not check the new behavior. Fix the test first. The implementation task after it must pass its Verify.

**Labels**: `[P]` = can run in parallel with other `[P]` tasks in the same phase (different files, no dependency). `[US#]` = user story (Phase 3 to Phase 6 only).

**Working rules for the executor**:
- Do not run `git commit`, `git push`, or change branches. The harness commits.
- Never print or log `GOOGLE_API_KEY`.
- If a provider call returns a transient 503 "high demand", re-run that one command. It is not a code failure.
- Before running `./run.sh` or any server on port 8082: if the port is busy, wait and retry for up to 10 minutes. If it is still busy, report it and skip that manual check. Never stop processes you did not start.

---

## Phase 1: Setup

**Purpose**: Branch check, new frontend dependencies, and config properties.

- [X] T001 Check the current branch is `main` or `003-thinking-answer-bubbles` (read-only; do not create, switch, or delete branches) in `.git/HEAD`. Verify: `test "$(git branch --show-current)" = main || test "$(git branch --show-current)" = 003-thinking-answer-bubbles`
- [X] T002 [P] Install `react-markdown@^10.1.0` and `remark-gfm@^4.0.1` as dependencies: run `npm install react-markdown@^10.1.0 remark-gfm@^4.0.1` inside `frontend/`, which writes `frontend/package.json` and `frontend/package-lock.json`. Verify: `cd frontend && npm ls react-markdown remark-gfm`
- [X] T003 [P] Add the line `support.reply.thinking.enabled=true` under the "Support service behaviour" block in `backend/src/main/resources/application.properties`. Verify: `grep -qx 'support.reply.thinking.enabled=true' backend/src/main/resources/application.properties`
- [X] T004 Change `spring.ai.google.genai.chat.max-output-tokens` from `1024` to `2048` in `backend/src/main/resources/application.properties` (research R-3: thought tokens count toward the cap). Verify: `grep -qx 'spring.ai.google.genai.chat.max-output-tokens=2048' backend/src/main/resources/application.properties`

Checkpoint: cd backend && mvn -q -B test && cd ../frontend && npm test

---

## Phase 2: Foundational (blocks all user stories)

**Purpose**: The provider route decision, the `thinking` event type, the reply-part seam and its settings, the SSE contract and PRD documents, and the browser SSE parser. No user story can start before this phase is done.

**Order inside this phase**: T005 (spike) runs first. The tag tasks T025 to T031 depend on the spike outcome.

### Research spike (R-1) first

- [X] T005 Run research spike R-1: `ThinkingSmokeIT#recordsThoughtAndAnswerPartsPerCallShape` in `backend/src/test/java/ai/caramel/support/live/ThinkingSmokeIT.java`. This is a live, key-gated call. Outcome A, **native** (the report shows thought parts, `thoughtParts` greater than 0, with `model=gemma-4-26b-a4b-it`): add `support.reply.thinking.mode=native` to `backend/src/main/resources/application.properties`. Record the result in `specs/003-thinking-answer-bubbles/research.md` (section R-1), set support.reply.thinking.mode, and skip the T025 to T031 tag-splitter tasks if mode=native. Outcome B, **tags** (no thought parts): record the result in research.md, add `support.reply.thinking.mode=tags` to application.properties, and carry out T025 to T031 (only if mode=tags). Verify: `cd backend && mvn -B test -Dtest='ThinkingSmokeIT#recordsThoughtAndAnswerPartsPerCallShape' && grep -Eq 'thoughtParts.*[1-9]' target/thinking-spike/report.txt`

  Note for Verify: in outcome B the `grep` fails by design. Then record outcome B and go to T025. Do not mark T005 [X] until the outcome is recorded in research.md and the mode property is set.

### Thinking event type and SSE encoding (backend)

- [X] T006 Write the failing test for the new event type: create `ChatEventThinkingTest` in `backend/src/test/java/ai/caramel/support/chat/ChatEventThinkingTest.java`. It asserts that `new ChatEvent.Thinking("abc").text()` equals `"abc"` and that `ChatEvent.Thinking` is a `ChatEvent`. Expected to FAIL until T008 (compile error: no such class). Verify: `cd backend && mvn -B test -Dtest=ChatEventThinkingTest`
- [X] T007 Write the failing test for the SSE frame: add a case to `ChatControllerStreamTest` in `backend/src/test/java/ai/caramel/support/web/ChatControllerStreamTest.java`. The case is named `thinkingFrameComesBeforeTokenFrame`. A stream of `Thinking("abc")`, `Token("x")`, `Done()` produces frames in order: `event: thinking` with data `"abc"` (JSON string), then `event: token` with data `"x"`, then `event: done`. Expected to FAIL until T008. Verify: `cd backend && mvn -B test -Dtest=ChatControllerStreamTest`
- [X] T008 Add `record Thinking(String text) implements ChatEvent {}` to the sealed interface in `backend/src/main/java/ai/caramel/support/chat/ChatEvent.java`. In the same change, add a `case ChatEvent.Thinking thinking ->` arm to the exhaustive switch in `toSse` in `backend/src/main/java/ai/caramel/support/web/ChatController.java`. The arm returns `ServerSentEvent.<String>builder(objectMapper.writeValueAsString(thinking.text())).event("thinking").build()`. Verify: `cd backend && mvn -B test -Dtest='ChatEventThinkingTest,ChatControllerStreamTest'`

### Reply-part seam (native route) and thinking settings (backend)

- [X] T009 Write the failing test for native routing: create `NativeReplyPartClassifierTest` in `backend/src/test/java/ai/caramel/support/chat/NativeReplyPartClassifierTest.java`. Build parts as `new Generation(AssistantMessage.builder().content(text).properties(Map.of("isThought", true)).build())` for a thought and without the property for an answer. Cases: a thought part gives `ChatEvent.Thinking`; an answer part gives `ChatEvent.Token`; an empty text gives no event; `finish()` gives an empty list. The classifier is built as `new NativeReplyPartClassifier(true)`. Expected to FAIL until T011. Verify: `cd backend && mvn -B test -Dtest=NativeReplyPartClassifierTest`
- [X] T010 [P] Create the interface `ReplyPartClassifier` in `backend/src/main/java/ai/caramel/support/chat/ReplyPartClassifier.java`. It has `ReplySession newSession()`. The nested interface `ReplySession` has `List<ChatEvent> accept(Generation part)` and `List<ChatEvent> finish()`. No behavior yet. Verify: `cd backend && mvn -q -B -DskipTests compile`
- [X] T011 Implement `NativeReplyPartClassifier` in `backend/src/main/java/ai/caramel/support/chat/NativeReplyPartClassifier.java`. Constructor `NativeReplyPartClassifier(boolean thinkingEnabled)` (store the flag; US2 uses it). A part whose metadata `isThought` is `TRUE` becomes `Thinking`. Any other part becomes `Token`. Empty text gives no event. `finish()` returns an empty list. Verify: `cd backend && mvn -B test -Dtest=NativeReplyPartClassifierTest`
- [X] T012 Write the failing test for the settings: create `SupportPropertiesThinkingTest` in `backend/src/test/java/ai/caramel/support/config/SupportPropertiesThinkingTest.java`. Cases: `support.reply.thinking.enabled` defaults to `true`; `support.reply.thinking.mode` defaults to `SupportProperties.Reply.Thinking.Mode.NATIVE`; `tags` binds to `Mode.TAGS`. Expected to FAIL until T013. Verify: `cd backend && mvn -B test -Dtest=SupportPropertiesThinkingTest`
- [X] T013 Add the field `Thinking thinking` (with `@DefaultValue`) as the last component of the `Reply` record in `backend/src/main/java/ai/caramel/support/config/SupportProperties.java`. Inside `Reply`, add `record Thinking(@DefaultValue("true") boolean enabled, @DefaultValue("NATIVE") Mode mode)` and `enum Mode { NATIVE, TAGS }`. Verify: `cd backend && mvn -B test -Dtest=SupportPropertiesThinkingTest`
- [X] T014 Update the test helper in `backend/src/test/java/ai/caramel/support/TestSettings.java` to pass the new argument to `new SupportProperties.Reply(...)`: `new SupportProperties.Reply.Thinking(true, SupportProperties.Reply.Thinking.Mode.NATIVE)`. Do this at every call site in that file. Verify: `cd backend && mvn -q -B test-compile`
- [X] T015 Write the failing test for the classifier bean: create `ReplyClassifierConfigTest` in `backend/src/test/java/ai/caramel/support/config/ReplyClassifierConfigTest.java`. Cases: with mode NATIVE the context has a `ReplyPartClassifier` bean of type `NativeReplyPartClassifier`; with mode TAGS the context fails at startup and the message contains `not implemented`. Expected to FAIL until T016. Verify: `cd backend && mvn -B test -Dtest=ReplyClassifierConfigTest`
- [X] T016 Create `ReplyClassifierConfig` in `backend/src/main/java/ai/caramel/support/config/ReplyClassifierConfig.java`. One `@Bean ReplyPartClassifier`. For mode NATIVE, return `new NativeReplyPartClassifier(props.reply().thinking().enabled())`. For mode TAGS, throw `IllegalStateException("support.reply.thinking.mode=tags is not implemented (research R-9)")`. Verify: `cd backend && mvn -B test -Dtest=ReplyClassifierConfigTest`

### Browser SSE parser and types (frontend)

- [X] T017 Write the failing parser tests: extend `frontend/tests/api/sseParser.test.ts`. Cases: an `event: thinking` frame with a JSON-string data line gives `{ type: 'thinking', text }`; malformed thinking data is ignored; a thinking event between two token events keeps arrival order; an unknown event name is still ignored. Expected to FAIL until T019. Verify: `cd frontend && npx vitest run tests/api/sseParser.test.ts`
- [X] T018 [P] Add `| { type: 'thinking'; text: string }` to the `ChatEvent` union in `frontend/src/types/chat.ts`. In `frontend/src/hooks/useChat.ts`, add a branch for `event.type === 'thinking'` that does nothing for now (the real behavior is added in Phase 3). Verify: `cd frontend && npx tsc --noEmit`
- [X] T019 Update `frontend/src/api/sseParser.ts`: an `event: thinking` frame decodes exactly like `token` (JSON string; malformed data is ignored) and returns `{ type: 'thinking', text }`. Do this by moving the decoding into a shared helper that takes the event type. Verify: `cd frontend && npx vitest run tests/api/sseParser.test.ts`

### SSE contract and PRD documents (required by constitution Principle V before implementation)

- [X] T020 [P] Update `specs/001-tech-support-chat/contracts/sse-events.md`: replace the grammar line for `stream` with `stream = *( thinking / token ) ( done / error )`. Add the `thinking` event from `specs/003-thinking-answer-bubbles/contracts/sse-thinking-event.md` (sections 1 and 2) and its server and client rules (sections 6 and 7). Verify: `grep -Fq 'thinking / token' specs/001-tech-support-chat/contracts/sse-events.md && grep -Fq 'event: thinking' specs/001-tech-support-chat/contracts/sse-events.md`
- [X] T021 [P] Update section 8 (API draft) of `001-prd.md` at the repository root: add the `thinking` SSE event and the `support.reply.thinking.enabled` setting. Verify: `grep -Fq 'thinking' 001-prd.md && grep -Fq 'support.reply.thinking.enabled' 001-prd.md`
- [X] T022 [P] Update section 8 (API draft) of `prd.md` at the repository root with the same two additions as T021. (Both files contain this table; `CLAUDE.md` names `prd.md` as the source of truth, so both are updated.) Verify: `grep -Fq 'thinking' prd.md && grep -Fq 'support.reply.thinking.enabled' prd.md`
- [X] T023 [P] Check and update `specs/001-tech-support-chat/contracts/chat-api.openapi.yaml`: where the SSE response is described, add the `thinking` event. Verify: `grep -Fq 'thinking' specs/001-tech-support-chat/contracts/chat-api.openapi.yaml`
- [X] T024 [P] Amend FR-023 in `specs/003-thinking-answer-bubbles/spec.md`: add a note that for this model reasoning cannot be turned off through configuration (research R-6). Disabled mode hides reasoning on the server, and the time to the first answer text is unchanged. Verify: `grep -Fq 'R-6' specs/003-thinking-answer-bubbles/spec.md`

### Tag-splitter tasks (only if mode=tags)

These tasks run only if the spike in T005 set `support.reply.thinking.mode=tags`. If the mode is native, skip T025 to T031 and mark them as skipped in your report.

- [ ] T025 (only if mode=tags) Write the failing test `ThinkingTagSplitterTest` in `backend/src/test/java/ai/caramel/support/chat/ThinkingTagSplitterTest.java`. Cases: an open and close `<thinking>` tag split at every character position across chunks gives the same output; text before and after the tags is kept; `finish()` flushes held text. Expected to FAIL until T026. Verify: `cd backend && mvn -B test -Dtest=ThinkingTagSplitterTest`
- [ ] T026 (only if mode=tags) Implement `ThinkingTagSplitter` in `backend/src/main/java/ai/caramel/support/chat/ThinkingTagSplitter.java`. It holds a partial tag across chunks and releases it at `finish()`. Verify: `cd backend && mvn -B test -Dtest=ThinkingTagSplitterTest`
- [ ] T027 (only if mode=tags) Write the failing test `TagReplyPartClassifierTest` in `backend/src/test/java/ai/caramel/support/chat/TagReplyPartClassifierTest.java`. Cases: tagged text is routed to `Thinking` and untagged text to `Token`; no tag text is ever emitted as `Token`; `finish()` emits held text. Expected to FAIL until T028. Verify: `cd backend && mvn -B test -Dtest=TagReplyPartClassifierTest`
- [ ] T028 (only if mode=tags) Implement `TagReplyPartClassifier` in `backend/src/main/java/ai/caramel/support/chat/TagReplyPartClassifier.java`. Each reply gets its own session that holds a `ThinkingTagSplitter`. Verify: `cd backend && mvn -B test -Dtest=TagReplyPartClassifierTest`
- [ ] T029 (only if mode=tags) Update `backend/src/test/java/ai/caramel/support/config/ReplyClassifierConfigTest.java`: mode TAGS now expects a `TagReplyPartClassifier` bean and no startup failure. Expected to FAIL until T030. Verify: `cd backend && mvn -B test -Dtest=ReplyClassifierConfigTest`
- [ ] T030 (only if mode=tags) Update `ReplyClassifierConfig` in `backend/src/main/java/ai/caramel/support/config/ReplyClassifierConfig.java`: mode TAGS returns `new TagReplyPartClassifier(...)` instead of throwing. Verify: `cd backend && mvn -B test -Dtest=ReplyClassifierConfigTest`
- [ ] T031 (only if mode=tags) Add the instruction to use `<thinking>` tags to `backend/src/main/resources/prompts/support-system.st`. This is a persona change, so run the persona check in CLAUDE.md: `cd backend && mvn -B test -Dtest=GuardrailEvalIT` (needs a key) and record the replies in the PR. Verify: `cd backend && mvn -B test -Dtest=ThinkingTagSplitterTest && grep -Fq '<thinking>' src/main/resources/prompts/support-system.st`

Checkpoint: cd backend && mvn -q -B test && cd ../frontend && npm test

---

## Phase 3: User Story 1 - See the Reasoning Separately From the Answer (Priority: P1) 🎯 MVP

**Story goal**: A "Thinking" bubble appears under the customer's message, fills as reasoning arrives, collapses with "Thought for N seconds" when the answer starts, and can be toggled with a mouse or the keyboard. The answer streams into its own bubble.

**Independent test**: With thinking enabled, send one in-scope question. The thinking bubble fills, collapses with its label when the answer begins, and the answer appears in a separate bubble. Toggle the bubble with the mouse and the keyboard.

### Backend tests (red) for US1

- [X] T032 [P] [US1] Write the failing tests in `ChatServiceThinkingTest` in `backend/src/test/java/ai/caramel/support/chat/ChatServiceThinkingTest.java`. The test uses a mocked model that returns `ChatResponse` objects. Four methods: `thoughtThenAnswerInOneResponse` (events are `Thinking`, `Token`, `Done`, in that order); `thoughtThenAnswerInSeparateResponses` (same order); `memoryHoldsOnlyUserAndAnswerAfterDone` (memory after `Done` is exactly a user message and an assistant message with the answer text, with no thought text); `secondTurnPromptHasNoThoughtText` (the second turn's prompt contains the first turn's user and answer messages and no thought text). Expected to FAIL until T041. Verify: `cd backend && mvn -B test -Dtest=ChatServiceThinkingTest`
- [X] T033 [P] [US1] Update `ChatServiceStreamTest` in `backend/src/test/java/ai/caramel/support/chat/ChatServiceStreamTest.java` for the memory refactor. The fake model returns `ChatResponse` objects (the `stream().chatResponse()` path). The test ChatClient no longer has `MessageChatMemoryAdvisor`. Keep the token-order and no-buffering assertions. Expected to FAIL until T041. Verify: `cd backend && mvn -B test -Dtest=ChatServiceStreamTest`
- [X] T034 [P] [US1] Update `ChatServiceFailureTest` in `backend/src/test/java/ai/caramel/support/chat/ChatServiceFailureTest.java` for the memory refactor. A failed turn leaves memory untouched because memory is never written. Assert that no write happened, instead of asserting a restore. Timeout and cancel assertions stay the same. Expected to FAIL until T041. Verify: `cd backend && mvn -B test -Dtest=ChatServiceFailureTest`
- [X] T035 [P] [US1] Update `MemoryWindowTest` in `backend/src/test/java/ai/caramel/support/chat/MemoryWindowTest.java` for the memory refactor. Each completed turn adds exactly two messages (user and answer). The first turn is still present after 12 turns. The 40-message window evicts whole turns. Expected to FAIL until T041. Verify: `cd backend && mvn -B test -Dtest=MemoryWindowTest`
- [X] T036 [P] [US1] Update `ConversationIsolationTest` in `backend/src/test/java/ai/caramel/support/chat/ConversationIsolationTest.java` for the memory refactor. Two conversation ids keep separate memory when the service writes memory itself. Expected to FAIL until T041. Verify: `cd backend && mvn -B test -Dtest=ConversationIsolationTest`
- [X] T037 [US1] Write the failing test `firstActivityTimerResetsOnThought` in `backend/src/test/java/ai/caramel/support/chat/ChatServiceThinkingTest.java`. Use a first-activity limit of 200 ms and a deadline of 5 s. A thought part at 0 ms and an answer part at 500 ms must not time out, because the timer resets on any model part. Expected to FAIL until T042. Verify: `cd backend && mvn -B test -Dtest='ChatServiceThinkingTest#firstActivityTimerResetsOnThought'`

### Backend implementation for US1

- [X] T038 [US1] Change `ChatService.stream` in `backend/src/main/java/ai/caramel/support/chat/ChatService.java`: read history with `chatMemory.get(conversationId)` before the call; call `chatClient.prompt().messages(history).user(message).stream().chatResponse()`; remove the `.advisors(...)` memory parameter and `.content()`. Iterate `getResults()` on each `ChatResponse`. Route each `Generation` through the injected `ReplyPartClassifier` session. Inject `ReplyPartClassifier` in the constructor. Verify: `cd backend && mvn -B -q -DskipTests compile`
- [X] T039 [US1] In `ChatService.stream` in `backend/src/main/java/ai/caramel/support/chat/ChatService.java`: after the stream completes normally, and before `Done`, call `chatMemory.add(conversationId, List.of(new UserMessage(message), new AssistantMessage(answerText)))`. `answerText` is the concatenation of `Token` text only. Remove `restoreMemory` and its calls. Verify: `cd backend && mvn -B test -Dtest='ChatServiceThinkingTest#memoryHoldsOnlyUserAndAnswerAfterDone+thoughtThenAnswerInOneResponse+thoughtThenAnswerInSeparateResponses+secondTurnPromptHasNoThoughtText'`
- [X] T040 [US1] Remove `MessageChatMemoryAdvisor` from `ChatClientConfig` in `backend/src/main/java/ai/caramel/support/config/ChatClientConfig.java`. Keep only `defaultSystem(systemPrompt)`. Update its class comment: memory is owned by `ChatService`. Verify: `cd backend && mvn -B test -Dtest='ChatServiceStreamTest,ChatServiceFailureTest,MemoryWindowTest,ConversationIsolationTest'`
- [X] T041 [US1] Make the classifier path pass the whole `ChatServiceThinkingTest` class. Check that `Thinking` is emitted before `Token`, that `Done` comes last, and that the memory write happens before `Done`. Fix `ChatService.java` if needed. Verify: `cd backend && mvn -B test -Dtest=ChatServiceThinkingTest`
- [X] T042 [US1] Apply the first-activity timer to raw model parts in `ChatService.stream` in `backend/src/main/java/ai/caramel/support/chat/ChatService.java`. Put `.timeout(Mono.delay(firstActivity), ...)` on the stream of parts before classification. Keep the overall deadline with `takeUntilOther` on the merged output. Verify: `cd backend && mvn -B test -Dtest='ChatServiceThinkingTest#firstActivityTimerResetsOnThought'`

### Frontend tests (red) for US1

- [X] T043 [P] [US1] Write the failing tests in `frontend/tests/hooks/useChat.thinking.test.tsx`. Cases: thinking text appends in arrival order; status becomes `streaming` and `thinkingStartedAt` is set at the first non-blank thinking text; the first `token` sets status `done` and `thinkingEndedAt`; blank-only thinking leaves no status; thinking that arrives after the first token is appended without changing status or timing. Expected to FAIL until T046. Verify: `cd frontend && npx vitest run tests/hooks/useChat.thinking.test.tsx`
- [X] T044 [US1] Add four optional fields to `ChatMessage` in `frontend/src/types/chat.ts`: `thinking?: string`, `thinkingStatus?: 'streaming' | 'done' | 'stopped'`, `thinkingStartedAt?: number`, `thinkingEndedAt?: number`. Verify: `cd frontend && npx tsc --noEmit`
- [X] T045 [US1] Implement the streaming part of thinking in `frontend/src/hooks/useChat.ts`. On `thinking`, append the text to the assistant message's `thinking` and, at the first non-blank text, set `thinkingStatus='streaming'` and `thinkingStartedAt=Date.now()`. On the first `token`, if a thinking status exists, set `thinkingStatus='done'` and `thinkingEndedAt=Date.now()`. Verify: `cd frontend && npx vitest run tests/hooks/useChat.thinking.test.tsx`
- [X] T046 [US1] Write the failing tests in `frontend/tests/components/ThinkingBubble.test.tsx`. Cases: the toggle has `aria-expanded="true"` while streaming and `aria-expanded="false"` after the answer starts; clicking, pressing Enter, and pressing Space each toggle it; the region has `aria-live="off"`; `aria-controls` points at the region's `id`; the labels are `Thinking...`, `Thought for 5 seconds`, `Thought for 1 second` (singular at 1), and `Stopped`. Expected to FAIL until T047. Verify: `cd frontend && npx vitest run tests/components/ThinkingBubble.test.tsx`
- [X] T047 [US1] Create `frontend/src/components/ThinkingBubble.tsx`. Export `thinkingLabel(status, startedAt, endedAt)` with N = `max(1, round((endedAt - startedAt) / 1000))`, using the singular "Thought for 1 second" when N is 1. The component has a native `<button>` toggle with `aria-expanded` and `aria-controls`, and a region `<div>` with `aria-live="off"` that shows the reasoning as a plain text child. `expanded = userToggle ?? (status === 'streaming')`; reset `userToggle` to `null` when status leaves `streaming`. Verify: `cd frontend && npx vitest run tests/components/ThinkingBubble.test.tsx`
- [X] T048 [US1] Write the failing test for scroll follow in `frontend/tests/components/ThinkingBubble.test.tsx`. Case: while streaming, the region's `scrollTop` moves to the bottom as text is appended, unless the customer has scrolled up inside the region; when the customer scrolls up, it stops following. Expected to FAIL until T049. Verify: `cd frontend && npx vitest run tests/components/ThinkingBubble.test.tsx -t follow`
- [X] T049 [US1] Implement scroll follow in `frontend/src/components/ThinkingBubble.tsx`. Use a `useEffect` on the thinking text that sets the region's `scrollTop` to `scrollHeight` unless the customer has scrolled up (track this with an `onScroll` handler that compares to the bottom). Verify: `cd frontend && npx vitest run tests/components/ThinkingBubble.test.tsx -t follow`
- [X] T050 [P] [US1] Write the failing test `frontend/tests/components/MessageBubble.thinking.test.tsx`. Cases: the thinking bubble renders above the answer text when `thinking` is non-blank; no thinking region when `thinking` is empty or whitespace-only; a user message renders with no thinking bubble. Expected to FAIL until T051. Verify: `cd frontend && npx vitest run tests/components/MessageBubble.thinking.test.tsx`
- [X] T051 [US1] Update `frontend/src/components/MessageBubble.tsx`: for assistant messages, render `<ThinkingBubble>` above the answer when `message.thinking?.trim()` is non-empty. The answer stays plain text in this story (Markdown is added in Phase 5). Pass the status, start time, end time, and text. Verify: `cd frontend && npx vitest run tests/components/MessageBubble.thinking.test.tsx`
- [X] T052 [P] [US1] Add styles for the thinking bubble to `frontend/src/styles.css`: a muted background, a smaller label, and a `max-height` with `overflow-y: auto` on the region. Verify: `cd frontend && npm run build`
- [X] T053 [US1] Re-run all existing frontend tests and fix any that break because of the new bubble. Do not change behavior that 001 defines. Verify: `cd frontend && npm test`

Checkpoint: cd backend && mvn -q -B test && cd ../frontend && npm test

---

## Phase 4: User Story 2 - No Thinking Available (Priority: P1)

**Story goal**: When thinking is off, or the model returns no reasoning, the chat behaves as it did in 001. Blank reasoning never shows a bubble.

**Independent test**: Set `support.reply.thinking.enabled=false` and send a question: no thinking bubble and no `thinking` frames. Then, with thinking on, use a reply with no reasoning: the same result.

- [X] T054 [US2] Write the failing tests in `NativeReplyPartClassifierTest` in `backend/src/test/java/ai/caramel/support/chat/NativeReplyPartClassifierTest.java`. Add: `disabledDropsThoughtParts` (with `new NativeReplyPartClassifier(false)`, a thought part gives no event, and an answer part still gives `Token`); `blankThinkingIsDropped` (a whitespace-only thought part gives no event). Expected to FAIL until T055. Verify: `cd backend && mvn -B test -Dtest=NativeReplyPartClassifierTest`
- [X] T055 [US2] Implement the flag in `NativeReplyPartClassifier` in `backend/src/main/java/ai/caramel/support/chat/NativeReplyPartClassifier.java`: when `thinkingEnabled` is false, drop thought parts. Drop thought parts whose text is blank. Verify: `cd backend && mvn -B test -Dtest=NativeReplyPartClassifierTest`
- [X] T056 [US2] Write the failing tests in `ChatServiceThinkingTest` in `backend/src/test/java/ai/caramel/support/chat/ChatServiceThinkingTest.java`. Two methods: `thinkingDisabledSendsNoThinkingEvent` (no `Thinking` event; memory holds the answer only) and `thinkingDisabledRequestsNoThoughts` (the prompt options have `includeThoughts` set to `false`). Expected to FAIL until T057. Verify: `cd backend && mvn -B test -Dtest='ChatServiceThinkingTest#thinkingDisabled*'`
- [X] T057 [US2] Update `ChatService.stream` in `backend/src/main/java/ai/caramel/support/chat/ChatService.java`: add `.options(GoogleGenAiChatOptions.builder().includeThoughts(replyLimits.thinking().enabled()))` to the prompt. Do NOT call `.model(...)` (research R-4: the model name comes from properties). Verify: `cd backend && mvn -B test -Dtest='ChatServiceThinkingTest#thinkingDisabled*'`
- [X] T058 [P] [US2] Write the regression guard `frontend/tests/hooks/useChat.noThinking.test.tsx`. Case: a stream with only `token` and `done` events leaves the message with no `thinking` fields and renders the same as 001. This test is expected to PASS now and must keep passing. If it fails, the change broke 001 behavior. Verify: `cd frontend && npx vitest run tests/hooks/useChat.noThinking.test.tsx`

Checkpoint: cd backend && mvn -q -B test && cd ../frontend && npm test

---

## Phase 5: User Story 3 - Readable, Safe Answers (Priority: P2)

**Story goal**: Answers show Markdown (headings, lists, tables, inline code, code blocks) with a Copy button on code blocks. Links open in a new tab only for http, https, and mailto. Images show as text. Raw HTML shows as visible text. Reasoning stays plain text.

**Independent test**: Ask for an answer with a heading, a numbered list, a table, inline code, and a fenced code block. Check that each is formatted, the Copy button works, and the strings `<img src=x onerror=alert(1)>` and `<script>` show as text.

- [X] T059 [US3] Write the failing test `frontend/tests/components/MarkdownContent.test.tsx`. Cases: a heading, an ordered list, an unordered list, a GFM table, inline code, and a fenced code block all render as their HTML elements. Expected to FAIL until T060. Verify: `cd frontend && npx vitest run tests/components/MarkdownContent.test.tsx`
- [X] T060 [US3] Create `frontend/src/components/MarkdownContent.tsx`: props `{ text: string }`, rendering `<ReactMarkdown remarkPlugins={[remarkGfm]}>{text}</ReactMarkdown>`. Do NOT add `rehype-raw`. Verify: `cd frontend && npx vitest run tests/components/MarkdownContent.test.tsx`
- [X] T061 [US3] Write the failing test `copy button` in `frontend/tests/components/MarkdownContent.test.tsx`. Each fenced code block has a `<button>` labeled "Copy code" that is reachable with Tab. Clicking it calls `navigator.clipboard.writeText` (mocked) with the exact code text (no trailing newline added or dropped) and shows the status text "Copied". Expected to FAIL until T062. Verify: `cd frontend && npx vitest run tests/components/MarkdownContent.test.tsx -t 'copy button'`
- [X] T062 [US3] Add the `pre` renderer to `frontend/src/components/MarkdownContent.tsx`: wrap each code block with the Copy button (label "Copy code") and a `role="status"` element that shows "Copied" after a successful copy. Verify: `cd frontend && npx vitest run tests/components/MarkdownContent.test.tsx -t 'copy button'`
- [X] T063 [US3] Write the failing test `links` in `frontend/tests/components/MarkdownContent.test.tsx`. `https://` and `http://` links and `mailto:` links become `<a>` with `target="_blank"` and `rel="noopener noreferrer"`. A `javascript:` link and any other scheme are shown as plain text with no `<a>` element. Expected to FAIL until T064. Verify: `cd frontend && npx vitest run tests/components/MarkdownContent.test.tsx -t links`
- [X] T064 [US3] Add the `a` renderer to `frontend/src/components/MarkdownContent.tsx`. Parse the target with `new URL()` inside `try`/`catch`. Allow only `http:`, `https:`, and `mailto:`. Otherwise render the link text only. Verify: `cd frontend && npx vitest run tests/components/MarkdownContent.test.tsx -t links`
- [X] T065 [US3] Write the failing test `images` in `frontend/tests/components/MarkdownContent.test.tsx`. `![logo](https://example.com/a.png)` renders as the text "logo" (or the source as text) and creates no `<img>` element, so no request is made. Expected to FAIL until T066. Verify: `cd frontend && npx vitest run tests/components/MarkdownContent.test.tsx -t images`
- [X] T066 [US3] Add the `img` renderer to `frontend/src/components/MarkdownContent.tsx`: return the alt text, or the source, as a text node. Verify: `cd frontend && npx vitest run tests/components/MarkdownContent.test.tsx -t images`
- [ ] T067 [US3] Write the failing test `raw HTML` in `frontend/tests/components/MarkdownContent.test.tsx` (SC-012). Input `<img src=x onerror=alert(1)>` and `<script>alert(1)</script>` both appear as visible text. The DOM has no `img` or `script` element from them, and a spy on `window.alert` is never called. Expected to FAIL until T068 (the strings disappear because raw HTML is dropped). Verify: `cd frontend && npx vitest run tests/components/MarkdownContent.test.tsx -t 'raw HTML'`
- [X] T068 [US3] Create `frontend/src/components/rawHtmlAsText.ts`: a remark plugin that converts every mdast `html` node (block and inline) into a `text` node with the same `value`. Walk the tree with a small recursive function; do NOT import `unist-util-visit`. Add it to `remarkPlugins` in `frontend/src/components/MarkdownContent.tsx` after `remarkGfm`. Verify: `cd frontend && npx vitest run tests/components/MarkdownContent.test.tsx -t 'raw HTML'`
- [X] T069 [US3] Write the failing test `scroll wrapper` in `frontend/tests/components/MarkdownContent.test.tsx`. Each table and each code block is inside an element with the class `scroll-x` (FR-039). Expected to FAIL until T070. Verify: `cd frontend && npx vitest run tests/components/MarkdownContent.test.tsx -t 'scroll wrapper'`
- [X] T070 [US3] Wrap `table` and `pre` in a `<div className="scroll-x">` in the renderers in `frontend/src/components/MarkdownContent.tsx`. Verify: `cd frontend && npx vitest run tests/components/MarkdownContent.test.tsx -t 'scroll wrapper'`
- [X] T071 [US3] Add styles to `frontend/src/styles.css`: `.scroll-x { overflow-x: auto; }`, code block and inline code styles, the Copy button style, and table borders. Verify: `cd frontend && npm run build`
- [X] T072 [P] [US3] Write the regression guard `frontend/tests/components/ThinkingBubble.plain.test.tsx`. Reasoning containing `**bold**`, `# heading`, and `<script>x</script>` is shown literally, with no `strong`, `h1`, or `script` element (FR-030). This is expected to PASS now because the bubble shows text. If it fails, the bubble is parsing Markdown and must be fixed in `ThinkingBubble.tsx`. Verify: `cd frontend && npx vitest run tests/components/ThinkingBubble.plain.test.tsx`
- [X] T073 [US3] Write the failing test `frontend/tests/components/MessageBubble.markdown.test.tsx`. An assistant answer `**bold**` renders a `strong` element through `MarkdownContent`. A user message with `**bold**` shows the literal asterisks. Expected to FAIL until T074. Verify: `cd frontend && npx vitest run tests/components/MessageBubble.markdown.test.tsx`
- [X] T074 [US3] Update `frontend/src/components/MessageBubble.tsx`: the assistant answer uses `<MarkdownContent text={message.content} />` inside its existing wrapper. The user message stays plain text. Update any existing test that selects `p.bubble__text` (in `frontend/tests/`) so it still finds the answer. Verify: `cd frontend && npx vitest run tests/components/MessageBubble.markdown.test.tsx && npx vitest run`

Checkpoint: cd backend && mvn -q -B test && cd ../frontend && npm test

---

## Phase 6: User Story 4 - Failures and Actions Keep Working (Priority: P2)

**Story goal**: A failed or interrupted reply marks the thinking bubble "Stopped" and keeps the reasoning received. The answer bubble shows the existing error and Retry. Retry clears both bubbles and resends the last message without duplicating it. New chat stops both streams and clears the screen. A reply with reasoning but no answer text fails.

**Independent test**: Force a failure during thinking, then during answering. Check the error and Retry, the "Stopped" label, and that Retry restarts both bubbles. Start New chat during thinking and check the screen clears.

### Backend (US4)

- [X] T075 [US4] Write the failing tests in `ChatServiceThinkingTest` in `backend/src/test/java/ai/caramel/support/chat/ChatServiceThinkingTest.java`. Three methods: `failureAfterThinkingLeavesMemoryUnchanged` (a provider error after a thought part gives `Failed` and memory is unchanged); `thinkingOnlyReplyFailsWithInternalError` (a thought-only reply that completes normally gives `Failed(INTERNAL_ERROR)`, no `Done`, and no memory write); `cancelWhileThinkingWritesNoMemory` (disposing during a thought part writes no memory and emits nothing afterward). Expected to FAIL until T076. Verify: `cd backend && mvn -B test -Dtest=ChatServiceThinkingTest`
- [X] T076 [US4] Implement the empty-answer rule in `ChatService.stream` in `backend/src/main/java/ai/caramel/support/chat/ChatService.java`: if the stream completes with no non-empty `Token` text, emit `Failed` with `ChatErrorCode.INTERNAL_ERROR` instead of `Done`, and write no memory. Verify: `cd backend && mvn -B test -Dtest=ChatServiceThinkingTest`

### Frontend (US4)

- [X] T077 [US4] Write the failing tests `stopped` in `frontend/tests/hooks/useChat.thinkingFailures.test.tsx`. Cases: a failure while thinking streams sets `thinkingStatus='stopped'`, keeps the reasoning received, and shows the error with Retry on the answer bubble; a failure after the first token sets `stopped` (not `done`); a stream that ends with neither `done` nor `error` sets `stopped`; a user abort sets `stopped`. Expected to FAIL until T078. Verify: `cd frontend && npx vitest run tests/hooks/useChat.thinkingFailures.test.tsx -t stopped`
- [X] T078 [US4] Implement the `stopped` marking in `frontend/src/hooks/useChat.ts`: on a failure, an abort, or a stream that ends without `done` or `error`, set `thinkingStatus='stopped'` on any message that has thinking text. Do not change the answer bubble's error handling. Verify: `cd frontend && npx vitest run tests/hooks/useChat.thinkingFailures.test.tsx -t stopped`
- [X] T079 [US4] Write the failing test `retry` in `frontend/tests/hooks/useChat.thinkingFailures.test.tsx`. Retry clears `thinking`, `thinkingStatus`, `thinkingStartedAt`, `thinkingEndedAt`, and `content`; it resends the last user message; the transcript does not gain a second copy of that user message. Expected to FAIL until T080. Verify: `cd frontend && npx vitest run tests/hooks/useChat.thinkingFailures.test.tsx -t retry`
- [X] T080 [US4] Implement the retry reset in `frontend/src/hooks/useChat.ts` so that it clears all thinking fields and the content, and resends without adding the user message again. Verify: `cd frontend && npx vitest run tests/hooks/useChat.thinkingFailures.test.tsx -t retry`
- [X] T081 [US4] Write the failing test `new chat` in `frontend/tests/hooks/useChat.thinkingFailures.test.tsx`. Calling New chat while thinking streams clears the messages, and a `thinking` event that arrives after the reset is ignored. Expected to FAIL until T082. Verify: `cd frontend && npx vitest run tests/hooks/useChat.thinkingFailures.test.tsx -t 'new chat'`
- [X] T082 [US4] Implement the New chat behavior in `frontend/src/hooks/useChat.ts` so that events from a stream that was stopped by New chat are dropped. Reuse the existing reset path. Verify: `cd frontend && npx vitest run tests/hooks/useChat.thinkingFailures.test.tsx -t 'new chat'`
- [X] T083 [P] [US4] Write the regression guard `frontend/tests/components/MessageBubble.thinking.test.tsx`. Add a case: a stopped thinking bubble shows the label "Stopped" above the answer's error banner, and the Retry button is on the answer bubble. Expected to PASS if T047 and T051 are correct. If it fails, fix `MessageBubble.tsx`. Verify: `cd frontend && npx vitest run tests/components/MessageBubble.thinking.test.tsx -t Stopped`

Checkpoint: cd backend && mvn -q -B test && cd ../frontend && npm test

---

## Phase 7: Polish & Cross-Cutting Concerns

**Purpose**: Project docs, full test suites, the quickstart run-through, and the record of the known latency gap.

- [X] T084 Update `CLAUDE.md` architecture notes: describe the `thinking` event, the rule that reasoning never goes into memory (FR-032), the per-request `includeThoughts` option, the model override rule (research R-4), `max-output-tokens=2048`, and `support.reply.thinking.enabled`. Do not contradict the constitution. Verify: `grep -Fq 'thinking' CLAUDE.md && grep -Fq 'includeThoughts' CLAUDE.md`
- [X] T085 Run the full backend suite in `backend/` and fix any regression in the 001 tests that are not in Phase 3 (for example `ClearConversationTest`, `ConversationBusyTest`, `RateLimitFilterTest`, `StreamingFlushTest`, `ApiKeyLeakTest`, `ConversationExpiryTest`). Check that no thinking response contains the API key (`ApiKeyLeakTest`). Verify: `cd backend && mvn -q -B test`
- [X] T086 Run the full frontend gates in `frontend/`: tests, production build, and the secret scan. Fix any failure. Verify: `cd frontend && npm test && npm run build && npm run verify:no-secrets`
- [X] T087 Quickstart §3 smoke check with thinking on: with the backend running on port 8082 (start it with `./run.sh` from the project root, or `cd backend && mvn spring-boot:run`), send one in-scope question and check that a `thinking` frame arrives. Verify: `curl -sN -X POST http://localhost:8082/api/chat -H 'Content-Type: application/json' -d '{"conversationId":"3f2b8c1e-9a4d-4e7b-8c2a-5d6e7f8a9b0c","message":"I get HTTP 429 errors after a short burst of requests. What should I check first?"}' | grep -q '^event:[ ]*thinking'`
- [X] T088 Quickstart §8 smoke check with thinking off: restart the backend you started with `SUPPORT_REPLY_THINKING_ENABLED=false`, send the same request as T087, and check that no `thinking` frame arrives. Stop only the process you started. Verify: `curl -sN -X POST http://localhost:8082/api/chat -H 'Content-Type: application/json' -d '{"conversationId":"3f2b8c1e-9a4d-4e7b-8c2a-5d6e7f8a9b0d","message":"I get HTTP 429 errors after a short burst of requests. What should I check first?"}' | tee /tmp/t088-verify.txt >/dev/null; grep -q '^event:[ ]*done' /tmp/t088-verify.txt && ! grep -q '^event:[ ]*thinking' /tmp/t088-verify.txt`
- [ ] T089 Run the browser checks in `specs/003-thinking-answer-bubbles/quickstart.md` §3 to §13 (thinking bubble, collapse, keyboard toggle, long answers, timing, Markdown, failures, New chat, rate limit). Write the outcome of each step, including the measured time to first thinking frame and to first answer frame (research R-2), in `specs/003-thinking-answer-bubbles/quickstart-results.md`. Verify: `test -s specs/003-thinking-answer-bubbles/quickstart-results.md`

Checkpoint: cd backend && mvn -q -B test && cd ../frontend && npm test

---

## Dependencies & Execution Order

### Phase dependencies

- **Phase 1 (Setup)**: no dependencies.
- **Phase 2 (Foundational)**: depends on Phase 1. Blocks all user stories. T005 (spike) must run first. T025 to T031 run only if the spike sets `mode=tags`.
- **Phase 3 (US1)**: depends on Phase 2. This is the MVP.
- **Phase 4 (US2)**: depends on Phase 2 and on T011 (classifier). It can run in parallel with Phase 3 when the classifier exists, but it is scheduled after US1 here.
- **Phase 5 (US3)**: depends on Phase 3 (`MessageBubble.tsx` and `ThinkingBubble.tsx` exist) and on T002 (dependencies installed).
- **Phase 6 (US4)**: depends on Phase 3 (the thinking fields and `useChat` streaming) and on Phase 2 (`ChatEvent.Thinking`).
- **Phase 7 (Polish)**: depends on all user stories.

### Within each phase

- Red tests before their implementation task.
- Implementation tasks that touch the same file are sequential (no `[P]`).
- `ChatService.java` is changed by T038, T039, T041, T042, T057, and T076, in that order.
- `useChat.ts` is changed by T018, T045, T078, T080, and T082, in that order.

### Story independence

- US1: independent of US2, US3, and US4 once Phase 2 is done.
- US2: changes only the classifier flag and the request option. It can be checked alone by setting `support.reply.thinking.enabled=false`.
- US3: changes only the answer rendering. Its Markdown tests do not depend on thinking.
- US4: depends on the thinking fields from US1, because it marks them "Stopped".

## Parallel Execution Examples

**Phase 2 (after T005)**:
- Run T018 with T017 (different files).
- Run T020, T021, T022, T023, and T024 together (documents only).

**Phase 3 (US1)**:
- Run T032, T033, T034, T035, and T036 together (backend red tests, different files).
- Run T043 and T050 together with the backend red tests (frontend files).
- Run T052 with T051 after T051 is done.

**Phase 5 (US3)**:
- Run T072 in parallel with the MarkdownContent work (a separate guard file).

## Implementation Strategy

### MVP first (User Story 1, plus Setup and Foundational)

1. Phase 1 (Setup).
2. Phase 2 (Foundational): run the spike first, then the event type, the classifier, the settings, the SSE documents, and the parser.
3. Phase 3 (US1). Stop here and check the independent test in quickstart §3 to §5.

US2 is also priority P1. Deliver it right after US1 (Phase 4) before calling the feature done, because it protects the 001 behavior (SC-011).

### Incremental delivery

1. Phase 4 (US2): thinking off and blank reasoning. Quick to check, and it protects the 001 behavior (SC-011).
2. Phase 5 (US3): Markdown answers and safety tests (SC-012).
3. Phase 6 (US4): failure, retry, and New chat.
4. Phase 7 (Polish): full gates and the quickstart run-through.

### Known gap to report, not to fix here

- SC-009 (first visible output within 2 s for 95%) is not met. Measured first visible output is 2.0 to 3.9 s, and the first answer text arrives 12 to 24 s after sending (research R-2). Record this in `quickstart-results.md` (T089) and in the PR. The constitution waiver for disabled mode (Principle IV, research R-6) must be written into the PR; no PR is created by these tasks.

## Summary

- Total tasks: 89 (T001 to T089). Of these, 7 (T025 to T031) run only if the spike sets mode=tags.
- Tasks per phase: Setup 4 (T001 to T004); Foundational 27 (T005 to T031); US1 22 (T032 to T053); US2 5 (T054 to T058); US3 16 (T059 to T074); US4 9 (T075 to T083); Polish 6 (T084 to T089).
- Tests before implementation: every behavior has a red-test task before its implementation task.
- Checkpoint lines: one at the end of each of the 7 phases.

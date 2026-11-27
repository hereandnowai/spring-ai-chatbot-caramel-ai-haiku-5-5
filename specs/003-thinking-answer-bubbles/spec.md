# Feature Specification: Thinking and Answer Bubbles

**Feature Branch**: `003-thinking-answer-bubbles` (no git branch created by this command)

**Created**: 2026-11-28

**Status**: Draft

**Extends**: `specs/001-tech-support-chat/spec.md`. Every 001 requirement this feature does not change stays in force. New requirements are numbered FR-021 onward and SC-009 onward. 001 requirements that this feature modifies are called out in the requirement text.

**Input**: User description: "Show the assistant's thinking in its own bubble and the final answer in a separate bubble, in the Caramel AI tech-support chat. Thinking is collapsible, answers render safe Markdown, and failure, retry, new-chat and rate-limit behavior is unchanged."

## User Scenarios & Testing *(mandatory)*

### User Story 1 - See the Reasoning Separately From the Answer (Priority: P1)

A customer asks a question. A "Thinking" bubble appears under their message and fills with the assistant's reasoning as it arrives. When the answer begins, the thinking bubble stops, reads "Thought for N seconds", and collapses. The answer then streams into its own bubble below it. The customer can expand and collapse the thinking bubble at any time.

**Why this priority**: Showing reasoning in its own place lets customers see how the assistant reached its answer, and keeps the answer easy to read. It is the core of this feature.

**Independent Test**: With thinking enabled, send one in-scope question. Confirm that a Thinking bubble appears under the question and fills, that it collapses with a "Thought for N seconds" label when the answer begins, and that the answer appears in a separate bubble below it. Then toggle the thinking bubble with the mouse and with the keyboard alone.

**Acceptance Scenarios**:

1. **Given** thinking is enabled and the customer has an empty chat, **When** they send an in-scope question and the assistant returns reasoning, **Then** a bubble labeled "Thinking" appears directly under the customer's message, above the answer bubble, and its text grows as reasoning arrives.
2. **Given** the thinking bubble is streaming, **When** the first answer text arrives, **Then** the thinking bubble stops, its label changes to "Thought for N seconds", the bubble collapses, and the answer begins streaming into a separate bubble below it.
3. **Given** a thinking bubble is collapsed, **When** the customer activates its toggle with a mouse, touch, Enter, or Space, **Then** the bubble expands to show the full reasoning. Activating it again collapses it.
4. **Given** a thinking bubble is on screen, **When** a customer uses assistive technology, **Then** the toggle announces whether the bubble is expanded or collapsed, and its name identifies it as the thinking section.
5. **Given** reasoning is streaming, **When** a screen reader user is listening, **Then** the reasoning text is not announced as it arrives. The answer bubble is announced as it is today (001 behavior).

---

### User Story 2 - No Thinking Available (Priority: P1)

Some customers' replies have no reasoning, either because the operator has turned thinking off or because the model returned none for a particular reply. In those cases the chat behaves exactly as it does today.

**Why this priority**: The feature must not change the chat for anyone who gets no reasoning, and it must be switchable off by operators.

**Independent Test**: Turn thinking off in configuration and send a question. Confirm that no thinking bubble appears and that the answer behaves as in 001. Then, with thinking on, use a reply that has no reasoning and confirm the same result.

**Acceptance Scenarios**:

1. **Given** thinking is turned off in configuration, **When** the customer sends any message, **Then** no thinking bubble appears, and messages, streaming, errors, retry and new chat behave exactly as they did before this feature.
2. **Given** thinking is on but the model returns no reasoning for a reply, **When** the answer streams, **Then** no thinking bubble appears and the answer streams as it does today.
3. **Given** the model returns reasoning that contains only whitespace, or no reasoning text at all, **When** the reply completes, **Then** no thinking bubble appears.

---

### User Story 3 - Readable, Safe Answers (Priority: P2)

Answers are displayed with formatting (paragraphs, headings, lists, tables, code) so customers can follow troubleshooting steps. Formatting never lets model output run code or inject page elements, and reasoning is always plain text.

**Why this priority**: Support answers often contain code and tables that are unreadable as raw text. Safety is a hard requirement, because model output is not trusted.

**Independent Test**: Ask for an answer that includes a heading, a numbered list, a table, inline code, and a fenced code block. Confirm each is displayed formatted, that the code block has a working Copy button, and that the injection test strings below render as plain text.

**Acceptance Scenarios**:

1. **Given** an answer contains paragraphs, headings, ordered and unordered lists, a table, inline code, or a fenced code block, **When** the answer is displayed, **Then** each element is displayed with its formatting.
2. **Given** an answer contains a fenced code block, **When** the customer activates its "Copy" button, **Then** the block's code text is copied exactly and the customer gets a confirmation that it was copied. The button is reachable and operable by keyboard.
3. **Given** an answer contains a link, **When** the customer activates it, **Then** it opens in a new tab, and the new page has no access to the chat page.
4. **Given** an answer contains a link whose address is not a web or email address (for example, one that would run script), **When** the answer is displayed, **Then** the link is shown as plain text and is not clickable.
5. **Given** the model output contains the text `<img src=x onerror=alert(1)>` or `<script>`, **When** the answer is displayed, **Then** both strings appear as visible text, no image or script element is created, and no script runs.
6. **Given** the reasoning contains Markdown or HTML markers (for example `**bold**`, `# heading`, or `<script>`), **When** the thinking bubble is displayed, **Then** those characters appear literally as plain text.

---

### User Story 4 - Failures and Actions Keep Working (Priority: P2)

If a reply fails or is interrupted while it is thinking or answering, the customer sees the existing error message and Retry on the answer bubble, and the thinking bubble is marked "Stopped". Retry clears both bubbles and starts the reply again. New chat during thinking stops everything and clears the screen, as it does today.

**Why this priority**: Failure recovery is already a 001 requirement. The thinking bubble must not break it or leave a reply stuck.

**Independent Test**: Force a failure during thinking, then during answering. Confirm the error and Retry appear on the answer bubble, the thinking bubble is marked "Stopped", Retry clears and restarts both bubbles, and New chat during thinking clears the screen.

**Acceptance Scenarios**:

1. **Given** the reply fails or is interrupted while reasoning is streaming, **When** the failure occurs, **Then** the thinking bubble is marked "Stopped" and keeps the reasoning received so far, and the answer bubble shows the existing error message with a Retry action.
2. **Given** the reply fails or is interrupted after the answer has started, **When** the failure occurs, **Then** the thinking bubble is marked "Stopped" in place of "Thought for N seconds", and the answer bubble shows the existing error message with a Retry action.
3. **Given** a reply has failed, **When** the customer activates Retry, **Then** both bubbles are cleared, the customer's last message is sent again without being retyped, a new thinking bubble starts empty, and the transcript does not gain a duplicate customer message.
4. **Given** reasoning is streaming, **When** the customer selects New chat, **Then** the stream stops, the screen clears, and nothing from the old reply appears afterward.
5. **Given** a reply is refused or fails with a rate limit, a busy conversation, a timeout, a provider outage, or a provider rate limit, **When** the failure occurs, **Then** the customer sees the same message as in 001 (FR-014 to FR-016), in the same place as today.

---

### Edge Cases

- **Reasoning that arrives after the answer has started**: It is appended to the thinking bubble. The bubble's expanded or collapsed state does not change, and the "Thought for N seconds" value does not change.
- **Very long reasoning**: The thinking bubble has a maximum display height. Text beyond that height scrolls inside the bubble, not the chat page. While reasoning streams, the bubble follows the newest text unless the customer has scrolled up inside it.
- **Empty thinking stream**: If no non-empty reasoning text arrives, no thinking bubble appears. Blank or whitespace-only reasoning counts as empty.
- **Reply completes with reasoning but no answer text**: The reply is treated as failed. The answer bubble shows the existing "Something went wrong" message (INTERNAL_ERROR) with Retry, and the thinking bubble is marked "Stopped".
- **Multi-turn follow-ups**: The assistant remembers earlier answers but not earlier reasoning. A follow-up that refers to an earlier answer is answered in context (001 FR-005). A follow-up that depends only on earlier reasoning and not on the answer text is not guaranteed.
- **Older client that does not know the `thinking` event**: It ignores those events, as 001 `contracts/sse-events.md` already requires, and shows the answer as before.
- **Interrupted partway through answering**: The partial answer stays visible and is marked incomplete, as in 001. The thinking bubble shows "Stopped" (see US4).
- **Long answer tables**: A table wider than its bubble scrolls horizontally inside the bubble. It does not stretch the chat layout.
- **Incomplete Markdown while streaming**: Partially received formatting (for example an unclosed code block) is displayed readably and becomes fully formatted when the reply completes.
- **Page reload**: Reasoning is not stored. A reloaded chat shows no thinking bubbles (out of scope).
- **Message sent while a reply is still streaming**: Input stays disabled until the reply completes or fails, as in 001.

## Requirements *(mandatory)*

### Functional Requirements

**Thinking stream and display**

- **FR-021**: When thinking is enabled, the assistant's reasoning MUST reach the customer's browser as a separate event type named `thinking`. Reasoning MUST NEVER be sent as, or mixed into, answer text events (001 `token` events).
- **FR-022**: Each `thinking` event MUST carry one text string, encoded the same way as answer text, and the customer's browser MUST append these strings in arrival order.
- **FR-023**: Thinking MUST be controlled by the operator setting `support.reply.thinking.enabled`, which defaults to on. When it is off, no reasoning is requested from the model, no `thinking` events are sent, and the chat behaves exactly as it did before this feature. The customer cannot change this setting, and the thinking budget is not configurable by the customer (out of scope).
  **Amendment (research R-6)**: for the current model (`gemma-4-26b-a4b-it` on Google AI Studio), reasoning cannot be turned off through configuration. The provider returns reasoning even when thoughts are not requested, and a thinking budget of 0 is rejected. When the setting is off, the server drops reasoning before it reaches the stream, so no `thinking` event is sent and nothing is stored. The provider still reasons, so the time to the first answer text is unchanged. This is recorded as a constitution Principle IV waiver in the pull request (plan.md, Constitution Check).
- **FR-024**: The thinking bubble MUST appear under the customer's message and above the answer bubble, when the first non-empty reasoning text arrives. It MUST be visually distinct from the answer bubble and labeled "Thinking" while reasoning streams.
- **FR-025**: When answer text begins, the thinking bubble MUST stop, show "Thought for N seconds", and collapse. N is the number of seconds from the first reasoning text to the first answer text, rounded to the nearest whole second with a minimum of 1. The singular "Thought for 1 second" MUST be used when N is 1.
- **FR-026**: The thinking bubble MUST be expanded while reasoning streams, so the customer can see it fill. Collapse at answer start (FR-025) is automatic. The customer MAY expand or collapse it at any time.
- **FR-027**: The thinking bubble MUST have a toggle that expands and collapses it. The toggle MUST be operable with a mouse, touch, Enter, and Space. It MUST expose its expanded or collapsed state to assistive technology, and its name MUST identify it as the thinking section.
- **FR-028**: Reasoning text MUST NOT be announced by screen readers while it streams. The answer bubble MUST keep 001's screen-reader behavior. Reasoning MUST NOT be announced by a live announcement at any time. A customer can read it by navigating to it.
- **FR-029**: The thinking bubble MUST have a maximum display height. Reasoning longer than that MUST scroll inside the bubble, not the chat page. While reasoning streams, the bubble MUST follow the newest text unless the customer has scrolled up inside it.
- **FR-030**: Reasoning MUST be displayed as plain text only. Markdown and HTML in reasoning MUST NOT be interpreted.
- **FR-031**: Reasoning that arrives after answer text has started MUST be appended to the thinking bubble without changing the bubble's expanded or collapsed state or its "Thought for N seconds" value.
- **FR-032**: Reasoning MUST NEVER be written to conversation memory, and MUST NEVER be sent back to the model on later turns. Conversation memory MUST hold only customer messages and final answer text. This applies to both successful and failed replies. Failed replies still restore memory to its state before the turn (001 `contracts/sse-events.md`, server rule 4).
- **FR-033**: Reasoning text MUST NOT appear in the answer bubble, in answer text events, or in conversation memory.
- **FR-034**: Reasoning is shown to customers, so the same guardrails that apply to answers (001 FR-008 to FR-012) apply to reasoning. The assistant's instructions MUST NOT contain secrets or internal-only business rules, because reasoning can repeat them. This feature does not change the instructions.

**Answer rendering**

- **FR-035**: Answer text MUST be rendered as Markdown with these elements displayed with their formatting: paragraphs, headings, ordered lists, unordered lists, tables, inline code, and fenced code blocks. Other common Markdown MAY be displayed with formatting. Images MUST NOT be loaded and MUST appear as plain text.
- **FR-036**: Each fenced code block MUST have a "Copy" button that copies the block's code text exactly and gives the customer confirmation that the copy happened. The button MUST be keyboard operable and labeled.
- **FR-037**: Links in answers MUST open in a new tab, and the new page MUST NOT have access to the chat page. Only web and email addresses (http, https, and mailto) MUST be displayed as links. Any other link target MUST be displayed as plain text and MUST NOT be clickable.
- **FR-038**: Raw HTML in model output MUST NEVER be rendered as HTML. It MUST appear as visible text. No script may run, and no element may be injected into the page from model output.
- **FR-039**: Tables and code blocks wider than the bubble MUST scroll horizontally inside the bubble.

**Failures, retry, and new chat (001 behavior, extended)**

- **FR-040**: The existing error messages and triggers of 001 (FR-014 to FR-018) MUST be unchanged. Rate-limit, busy, timeout, provider-unavailable, and provider-rate-limit messages MUST keep their existing wording and meaning.
- **FR-041**: If a reply fails or is interrupted while reasoning or answering, the answer bubble MUST show the existing error message with a Retry action, and the thinking bubble MUST be marked "Stopped" and keep the reasoning received so far. This modifies 001 FR-017 for the thinking bubble only.
- **FR-042**: Retry MUST clear both bubbles and resend the customer's last message without adding it again to the transcript. The new reply MUST start with an empty thinking bubble, as in 001 FR-017.
- **FR-043**: New chat MUST stop both streams (reasoning and answer), clear the screen, and clear conversation memory, as 001 FR-013 requires. Nothing from the stopped reply may appear afterward.
- **FR-044**: 001 FR-015 (the 60-second limit for a reply) MUST cover the whole reply, including its reasoning. Reasoning text counts as visible output for the first-visible-output target (FR-003, SC-009).
- **FR-045**: Each reply counts as one customer message toward the rate limit in 001 FR-016. Reasoning does not add to the count.
- **FR-046**: An older client that does not know the `thinking` event MUST still show the answer. Unknown events MUST be ignored, as 001 `contracts/sse-events.md` requires.
- **FR-047**: A reply that completes with reasoning but no answer text MUST be treated as a failed reply, with the INTERNAL_ERROR message and Retry, as in the Edge Cases above.

### Key Entities *(include if feature involves data)*

- **Reply**: Extends 001. Holds an optional thinking part, a final answer text, and a status (complete, interrupted, or failed).
- **Thinking part**: The reasoning belonging to one reply. Holds its text, its state (streaming, finished with a duration, or stopped), and whether it is expanded. It is never stored outside the active browser session and the reply itself (see FR-032, and out of scope: saving, feature 004).
- **Conversation memory**: Holds only customer messages and final answer text. It never holds a thinking part (FR-032).

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-009**: Under normal load, the first visible output of a reply (reasoning or answer text) appears within 2 seconds for at least 95% of customer messages. This extends 001 SC-001 to include reasoning.
- **SC-010**: In 100% of automated test runs, zero characters of reasoning appear in the answer bubble, in answer text, or in the conversation memory used for later turns.
- **SC-011**: With thinking turned off, or with a reply that has no reasoning, 100% of the 001 automated tests still pass, and the visible behavior matches 001 in every case tested.
- **SC-012**: In 100% of tests that send `<img src=x onerror=alert(1)>` or `<script>` in model output, both strings appear as visible text, no image or script element is created, and no script runs.
- **SC-013**: In 100% of keyboard-only tests, a customer can expand and collapse the thinking bubble, and assistive technology reports whether it is expanded or collapsed.
- **SC-014**: In 100% of tests where a reply fails or is interrupted during reasoning, the thinking bubble shows "Stopped" and the answer bubble shows the error with Retry.
- **SC-015**: In 100% of tests where an older client receives `thinking` events, it shows the full answer.

## Clarifications

### Session 2026-11-28

Run in unattended mode. No question was put to a person. Each open point below was decided by the most reasonable default, and the decision is recorded here so it can be changed in planning.

- **Q: Does an interruption after answering starts mark the thinking bubble "Stopped", or keep "Thought for N seconds"?** A: The brief says the thinking bubble is marked "Stopped" when a reply fails or is interrupted. The spec applies that to every failure or interruption, including after answer text has started (FR-041, US4 scenario 2). The reasoning received stays visible. This is the literal reading of the brief.
- **Q: Is the thinking bubble expanded or collapsed while reasoning streams?** A: Expanded, so the customer sees it fill. It collapses when answer text begins (FR-026).
- **Q: Does the 60-second reply limit include reasoning?** A: Yes. The limit covers the whole reply, and the 001 value is unchanged (FR-044).
- **Q: Should screen readers announce the thinking bubble when it finishes?** A: No. Reasoning is never announced by a live announcement. The answer bubble keeps 001 behavior (FR-028).
- **Q: What happens when a reply has reasoning but no answer text?** A: It is a failed reply with the existing INTERNAL_ERROR message and Retry (FR-047).
- **Q: How are images and other Markdown handled?** A: Images are not loaded and show as text. Other common Markdown may be formatted. Links are limited to http, https, and mailto (FR-035, FR-037).
- **Q: Does the rate limit count reasoning as separate messages?** A: No. One reply is one message (FR-045).

## Assumptions

- Sign-in is required for chat, as specified in `002-prd-user-auth.md`. Thinking events are sent only on authenticated chat requests. This supersedes 001's assumption that customers chat without signing in. This feature does not change how authentication works.
- The reasoning is produced by the model itself and is not a separate service. Its length and detail are chosen by the model. The customer cannot change them, and no thinking budget is set by this feature.
- The named contract items (the `thinking` event, the `support.reply.thinking.enabled` setting, and the Thinking and Stopped labels) are kept because the project constitution (v2.1.0, Principles III to V) and the brief require them. They are not implementation choices.
- Reasoning is not stored after the page is reloaded. Saving thinking or conversations belongs to feature 004.
- The existing error messages and their wording stay as they are (001 FR-014 to FR-018). Only the place they appear changes, which is the answer bubble.
- Dependencies: Constitution Principle V requires that `001-prd.md` section 8, `specs/001-tech-support-chat/contracts/sse-events.md`, and the CLAUDE.md architecture notes describe the `thinking` event before implementation begins. Those documents are not changed by this specification.
- Dependencies: Model support for reasoning output is taken from the configured provider path. Whether the chosen model returns reasoning is checked during planning. If it returns none, the reply is handled as "no thinking" (US2), and a reply with reasoning but no answer text is a failure (FR-047).
- The first-visible-output target and the reply time limit are the 001 values. Thinking can make a reply longer, and this feature does not change those values.

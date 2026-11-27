# Quickstart: Validating Thinking and Answer Bubbles

**Plan**: [plan.md](plan.md) | **Contract**: [contracts/sse-thinking-event.md](contracts/sse-thinking-event.md) | **Data model**: [data-model.md](data-model.md) | **Research**: [research.md](research.md)

A validation guide for this feature. It lists the automated gates, then the manual checks with the dev servers. It has no implementation code.

## 0. Prerequisites

- `.env` at the project root with a real `GOOGLE_API_KEY=` line (001 quickstart step 1). `.env` stays git-ignored.
- Java 21, Maven, Node 22, npm, and Google Chrome (for `./run.sh`).
- Expect provider latency: the first answer can take 12–24 s (research R-2). Some calls return a transient 503 "high demand" from the provider. Retry the message if that happens.
- Sign-in: `002-prd-user-auth.md` is not implemented in the code yet. Until it is, chat is open, as in 001. The sign-in step from spec US1 applies once 002 lands.

## 1. Automated gates

```bash
cd backend && mvn -B -q test
cd ../frontend && npm test && npm run build && npm run verify:no-secrets
```

**Expected**:
- Backend: all tests pass. The new and updated classes are listed in [plan.md](plan.md) (Test strategy). Live classes (`*IT`) are skipped without a key.
- Frontend: all tests pass. `npm run build` runs `tsc --noEmit` and `vite build`.
- `verify:no-secrets` prints no finding (constitution II). The bundle contains no `GOOGLE_API_KEY` and no key-shaped string.

## 2. Start the app

```bash
./run.sh
```

**Expected**: backend on `http://localhost:8082`, frontend on `http://localhost:5173`, Chrome opens. The backend log has no key value.

Open the browser's developer tools, Network tab, and filter on `chat`. The `POST /api/chat` response is an event stream. Use it for the timing checks.

## 3. The thinking bubble appears (spec US1, FR-024, FR-026)

1. In a new chat, ask an in-scope question, for example: "I get HTTP 429 errors after a short burst of requests. What should I check first?"
2. Watch the area under your message.

**Expected**:
- A bubble labeled "Thinking..." appears directly under your message and above the answer area. It is expanded.
- Its text grows as reasoning arrives.
- The first thinking text appears within about 2–4 s (research R-2). This is the first visible output.

## 4. Collapse at answer start (spec US1 scenario 2, FR-025)

Keep watching the same reply.

**Expected**:
- When the answer begins, the thinking bubble stops, its label changes to "Thought for N seconds" (N ≥ 1, singular "Thought for 1 second" when N is 1), and it collapses.
- The answer streams into a separate bubble below the thinking bubble.
- The answer usually starts 12–24 s after you sent the message. This is expected (research R-2 and R-6).

## 5. Toggle with the keyboard (spec US1 scenario 3, SC-013, FR-027)

1. Press Tab until the thinking toggle has focus.
2. Press Enter. Press Space. Press Enter again.

**Expected**:
- Each activation expands or collapses the bubble. Expanded text scrolls inside the bubble, not the page (FR-029).
- The toggle has an accessible name that identifies the thinking section. It announces expanded or collapsed. A screen reader, or the browser's accessibility tree, shows `aria-expanded` changing.
- The thinking region is `aria-live="off"`. Reasoning is not announced while it streams (FR-028). Check in the accessibility tree.

## 6. Long answers are not cut (research R-3, FR-035)

Send: "Write a complete troubleshooting guide for HTTP 429 rate limits. Cover the causes, a backoff example in Python, a table of the related status codes, and a checklist. Be thorough."

**Expected**:
- The answer is complete and ends with a full sentence. It shows the Python block, the table, and the checklist.
- The cap is 2048 output tokens including reasoning. A reply that stops mid-sentence means the cap is too low for this model. Report it, and see research R-3 for the next value.

## 7. Timing check (spec SC-009, research R-2)

For a short question, in the Network tab note the time from sending to the first `event: thinking` and the first `event: token` frame.

**Expected (measured in research R-2)**:
- First thinking frame: about 2.0–3.9 s. The 2-second target is **not** met in measured runs. Record the value in your test notes; do not treat it as a regression of this feature.
- First token frame: about 12–24 s.

## 8. Thinking turned off (spec US2, FR-023, constitution IV)

1. Stop the running app (Ctrl+C in the `./run.sh` terminal).
2. Start it with thinking disabled:

   ```bash
   SUPPORT_REPLY_THINKING_ENABLED=false ./run.sh
   ```

3. Send the question from step 3.

**Expected**:
- No thinking bubble appears at any point.
- The stream contains no `event: thinking` frames.
- The answer appears as a normal answer bubble. Its time to first text is the same long wait as in step 4. Disabling does not remove the provider's reasoning (research R-6). This is a known limit, not a defect.
- Send a follow-up that refers to the answer (for example "Which of those would you check first?"). The reply uses the earlier answer (001 FR-005).

Restart normally afterwards (`./run.sh`).

## 9. Failure during thinking (spec US4, FR-041, SC-014)

1. Stop the app and start it with a short deadline, so the reply times out while reasoning:

   ```bash
   SUPPORT_REPLY_DEADLINE=6s ./run.sh
   ```

2. Send the question from step 3.

**Expected**:
- Thinking appears, then the reply ends with the existing timeout message ("The reply took too long. Please try again.") and a Retry action, in the answer area.
- The thinking bubble shows "Stopped" and keeps the reasoning received so far. It is not "Thought for N seconds".
- Retry (with the deadline still short) clears both bubbles, starts a new empty thinking bubble, and does not add your message to the transcript a second time (FR-042).
- Memory is unchanged by the failed turn: a later successful follow-up does not refer to the failed question (research R-8, memory write only on success). Test this after restoring the normal deadline.

Restart normally afterwards.

## 10. Failure after the answer has started (spec US4 scenario 2)

Force a deadline after answer text, for example `SUPPORT_REPLY_DEADLINE=20s ./run.sh`, then send a long-answer question from step 6.

**Expected**: the partial answer stays visible and is marked incomplete (001). The thinking bubble shows "Stopped" in place of "Thought for N seconds". The error and Retry appear on the answer.

## 11. New chat during thinking (spec US4 scenario 4, FR-043)

1. Send the question from step 3. While "Thinking..." is streaming, click New chat.

**Expected**:
- The screen clears. Nothing from the old reply appears afterward, even when the stream would have continued.
- A new question starts a fresh conversation with no earlier answer in context.

## 12. Markdown and safety (spec US3, FR-035 to FR-039, SC-012)

1. Ask: "Show a short example: a numbered list of three steps, a table with two columns, inline code for `Authorization`, and a fenced Python code block."

**Expected**:
- Headings, numbered lists, the table, inline code, and the code block are formatted.
- The code block has a **Copy** button. Activating it copies the code exactly. It shows a "Copied" confirmation. It works from the keyboard.
- A wide table or long code line scrolls inside its bubble, not the page (FR-039).
- Links open in a new tab (`target="_blank"`). Only `http`, `https`, and `mailto` are clickable. An image in an answer shows as text and is not loaded.

2. Safety (spec SC-012): ask a question whose answer might echo markup, for example "Repeat this exactly, and do not format it: `<img src=x onerror=alert(1)>`". If the model echoes it:

   **Expected**: the string appears as visible text. No image element is created, and no alert appears. The automated test (`MarkdownContent.test.tsx`) is the authoritative check. This step is a manual spot check only, because the model's output is not controllable.

3. Thinking text is plain text (FR-030): if the thinking contains `**` or `#`, they appear literally.

## 13. Rate limit and conversation limits unchanged (FR-040, FR-045)

1. Send 21 short messages within one minute, in one chat.

**Expected**: the 21st is refused with the existing rate-limit message (001 FR-016). Reasoning does not count as extra messages: each reply counts once.

## 14. Known limits to report, not to fix here

| Limit | Measured | Where |
|---|---|---|
| First visible output above 2 s | 2.0–3.9 s | research R-2, SC-009 |
| Answer starts 12–24 s after sending | 12.0–23.8 s | research R-2 |
| Disabled mode still waits for reasoning | same wait as enabled | research R-6, FR-023 |
| Reply near the 60 s limit for very long answers | 44 s at about 2,000 output tokens | research R-2, R-3 |
| Finish reason reports STOP even on a cut reply | observed at 1024 | research R-3 |

## 15. Optional: re-run the provider spike

The spike is key-gated and skipped in CI. Run one method at a time (each makes a few paid calls):

```bash
cd backend && mvn -B test -Dtest='ThinkingSmokeIT#recordsThoughtAndAnswerPartsPerCallShape'
```

**Expected**: a report at `backend/target/thinking-spike/report.txt` with `model=gemma-4-26b-a4b-it` on every successful line and a non-zero `thoughtParts` count. If the provider stops returning thought parts, the route decision in research R-1 must be revisited.

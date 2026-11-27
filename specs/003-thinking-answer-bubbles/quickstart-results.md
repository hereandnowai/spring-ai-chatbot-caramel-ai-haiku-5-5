# Quickstart Results: Thinking and Answer Bubbles (T089)

**Run date**: 2026-11-28 (local time, +05:30). **Run by**: unattended Phase 7 session.
**Guide**: [quickstart.md](quickstart.md). **Research**: [research.md](research.md).

## Environment and limits of this run

- Backend started by this session on `localhost:8082` (`mvn spring-boot:run`), with thinking on, then with `SUPPORT_REPLY_THINKING_ENABLED=false` (T088). Each process was stopped by this session after its use. The 8082 listener that was busy at the start belonged to another session and was not touched.
- **No browser automation is available in this session.** Every step that needs the UI (§3 to §6, §9 to §11, and the visual part of §12) is **not run**. Automated component tests cover the same behavior, but they are not a substitute for the manual pass.
- Measurements were taken with `curl` against the SSE endpoint, not from the browser's Network tab.

## Result summary

| Step | Outcome in this run |
|---|---|
| §3 Thinking bubble appears | **Not run** (no browser). API check: thinking frames arrive (T087 passes). |
| §4 Collapse at answer start | **Not run** (no browser). |
| §5 Keyboard toggle, accessibility | **Not run** (no browser). Covered by `ThinkingBubble.test.tsx` (automated). |
| §6 Long answers not cut | **Not run** (no browser, and each live call is paid). |
| §7 Timing check | **Measured over HTTP. The server path shows a defect** (see below). |
| §8 Thinking turned off | **Run over HTTP (T088 passes).** No `thinking` frame; 13 `token` frames and one `done`. UI bubble absence not checked in a browser. |
| §9 Failure during thinking | **Not run** (needs a short deadline restart and the UI). |
| §10 Failure after answer starts | **Not run.** |
| §11 New chat during thinking | **Not run** (no browser). |
| §12 Markdown and safety | **Not run** in a browser. Automated: `MarkdownContent.test.tsx`, `MessageBubble.markdown.test.tsx` (pass in `npm test`). |
| §13 Rate limit | **Not run live** (21 paid calls). Automated: `RateLimitFilterTest` (passes in `mvn test`). |

## §7 Timing (research R-2), measured

Thinking on, short in-scope question, `curl -sN` to `POST /api/chat`:

| Run | Server path (`ChatService` to SSE) | Notes |
|---|---|---|
| curl single run, time-to-first-byte | first byte **16.27 s**, total 16.27 s | 17 thinking and 15 token frames, all delivered at the end |
| Timing script, run 1 | first thinking frame **17.81 s**; first token 17.81 s; done 17.82 s | 20 thinking, 15 token, 1 done |
| Timing script, run 2 | no event frames | Pre-stream `PROVIDER_UNAVAILABLE` (transient provider "high demand") |
| Timing script, run 3 | first thinking frame **18.01 s**; first token 18.01 s; done 18.01 s | 19 thinking, 16 token, 1 done |

**Raw provider path, same day** (`ThinkingSmokeIT#recordsThoughtAndAnswerPartsPerCallShape`, raw `ChatModel.stream`, thinking on):

| Call | First part (`firstPartMs`) | First answer part (`firstAnswerMs`) | Total |
|---|---|---|---|
| 1 | 2250 ms | 9416 ms | (report) |
| 2 | 2020 ms | 15761 ms | (report) |
| Other calls | 503 "high demand" (transient) | | |

The earlier phase-2 spike reported first part 2.0 to 3.9 s and first answer 12 to 24 s (research R-2). Today's raw first part is in the same range.

### Finding: the server path does not deliver frames as they are produced

With the same provider reachable and the raw first part at about 2.0 to 2.3 s, the server's first SSE byte arrives at about 16 to 18 s. Thinking, token and done frames arrive together at the end of the reply, not as they are produced. This contradicts constitution Principle IV (rendered token by token; first visible output about 2 s) and research R-2, and it is **not** explained by the provider.

What was checked:
- `ChatController.chat` and `ChatService.stream` contain no `collectList`, `buffer`, `cache`, `replay`, `publish`, `share`, or `block`. `switchOnFirst`, `concatMapIterable`, and `takeUntilOther` pass items through as they arrive.
- `application.properties` has no compression setting that would buffer the response.
- `StreamingFlushTest` passes, but it uses a mocked model, so it does not exercise the real provider stream.

Not yet checked (the next step): whether the delay comes from the `ChatClient` `.stream().chatResponse()` path, which the raw spike does not exercise. The check is a timed comparison of `ChatModel.stream` and the `ChatClient` path in one JVM, with the same prompt and options.

**Status**: open defect. Not fixed in this phase. Reported in the Phase 7 final report.

## §8 Thinking off (T088)

Backend started with `SUPPORT_REPLY_THINKING_ENABLED=false`. Same question, conversation `3f2b8c1e-9a4d-4e7b-8c2a-5d6e7f8a9b0d`:

- `event:thinking` frames: **0**
- `event:token` frames: **13**
- `event:done` frames: **1**
- `event:error` frames: 0

Timing was not recorded for this mode in this run.

## Not measured in this run

- Time to first visible output in the **browser** (the 2-second target is measured at the HTTP layer only here).
- Time to first thinking and answer in a browser with the bubble rendered.
- All UI steps listed above.

## Re-verification run (Phase 7 re-run, same date)

Re-ran T084 to T088 and the checkpoint. T089 stays open: its browser steps (§3 to §6, §9 to §11, and the UI part of §12) still cannot run in this session, so the file being non-empty does not complete the task.

- **T087 (thinking on)**: its Verify passes. A timed run gave 25 `thinking`, 13 `token`, and 1 `done` frames. **All three event types arrived at 19.75 s after the request, in one batch.** The total time was 19.76 s. This is the same streaming defect as in the section above, reproduced. Frames are not delivered as they are produced.
- **T088 (thinking off)**: its Verify passes. The backend was restarted with `SUPPORT_REPLY_THINKING_ENABLED=false`. Result: 0 `thinking`, 15 `token`, 1 `done`, 0 `error`.
- **Backend suite**: `mvn -q -B test` exits 0. 63 tests, 0 failures, 0 errors, 0 skipped. `ApiKeyLeakTest` (2 tests), `StreamingFlushTest` (1), and `ChatControllerStreamTest` (8) all pass. The expected `support.reply.thinking.mode=tags is not implemented` startup failure is logged by `ReplyClassifierConfigTest`, which asserts it.
- **Frontend gates**: `npm test` gives 61 tests in 14 files, all passing. `npm run build` passes. `npm run verify:no-secrets` reports OK.
- The backend started for these checks was stopped after use. Only the processes this session started were stopped.
- An extra in-session request (message `x`, conversation `3f2b8c1e-...0c`) was sent by mistake during the timed check. It may have added one turn to that conversation's in-memory history. It does not affect any result above.

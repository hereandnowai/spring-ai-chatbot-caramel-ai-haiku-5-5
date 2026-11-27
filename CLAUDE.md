# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project status and commands

The backend (`backend/`, Spring Boot 4.1.1 and Spring AI 2.0.1) and the frontend (`frontend/`, React 19, TypeScript, and Vite) are implemented. `prd.md` is the source of truth for scope. The spec, plan, and tasks are under `specs/001-tech-support-chat/`.

Setup: copy `.env.example` to `.env` at the repository root and set `GOOGLE_API_KEY`, `POSTGRES_*`, `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, and `SESSION_COOKIE_SECURE`. The backend refuses to start if the key is missing. Values are never committed or printed.

Docker is required. Backend tests need a running Docker engine, because Testcontainers starts PostgreSQL 17 (`pgvector/pgvector:pg17`) for them. The local database comes from `compose.yaml` at the repository root:

- Start the database: `docker compose up -d`
- Check it is healthy: `docker compose ps`
- Stop it and keep its data: `docker compose stop postgres`
- Remove the containers: `docker compose down` (never add `-v` unless you want to delete the data volume)

The schema is managed only by Flyway. Migrations live in `backend/src/main/resources/db/migration`. Never edit a migration that has already run; add a new `V<n>__` file. Hibernate DDL and SQL schema initialization stay off.

Backend, run from `backend/`:

- Build: `mvn -q -B -DskipTests package`
- Run (port 8082): `mvn spring-boot:run`
- All tests: `mvn -q -B test` (the live tests are skipped without a key)
- One test class: `mvn -B test -Dtest=ChatServiceStreamTest`
- Live provider smoke test (needs a key): `mvn -B test -Dtest=ProviderSmokeIT`
- Live guardrail evals (needs a key; replies are written to `backend/target/eval-report/` for review): `mvn -B test -Dtest=GuardrailEvalIT`
- Auth and security tests (need Docker): `mvn -B test -Dtest=UnauthenticatedChatTest,CrossUserConversationTest,PasswordStorageTest,SessionCookieFlagsTest,AuthLogLeakTest`. These are the four constitution tests (their plan names are `ChatEndpointsAuthTest`, `ConversationOwnershipTest`, the hash check in `UserRepositoryTest`, and `SessionCookieTest`) plus the log-leak check.

Frontend, run from `frontend/`:

- Dev server (port 5173, proxies `/api` to 8082): `npm run dev`
- All tests: `npm test`
- One test file: `npx vitest run tests/api/sseParser.test.ts`
- Type-check and production build: `npm run build`
- Secret scan of the build (run after `npm run build`): `npm run verify:no-secrets`

There is no linter configured. `npx tsc --noEmit` is the only static check on the frontend.

## What we're building

Caramel AI tech-support chat assistant: a customer-facing chat UI for an LLM inferencing platform, answering questions about API usage, model selection, errors, rate limits, latency, billing, and integration. Full requirements are in `prd.md`.

## Planned architecture

Request path:

React + TypeScript SPA → HTTP/SSE → Spring Boot backend (Spring AI) → Google AI Studio → `gemma-4-26b-a4b-it`

- Keep the backend layers separate: controller (HTTP/SSE), service (ChatClient orchestration, system prompt, conversation handling), and Spring AI configuration (model, API key, chat memory).
- Conversation memory is Spring AI chat memory, held in memory and keyed by the signed-in user ID and a `conversationId` the client supplies. Chat memory does not survive a server restart, and chat history is not persisted across sessions. User accounts are stored in PostgreSQL.
- The system prompt defines the Caramel AI support persona and scope limits. Persona and guardrail changes belong there, not in the UI.

API (draft):

- `POST /api/chat`: body `{ conversationId, message }`, reply streamed over SSE. The stream is `*(thinking / token) (done / error)`. `token` events carry answer text. `thinking` events carry the model's reasoning, as a separate event type, and are never mixed into `token`. The contract is in `specs/001-tech-support-chat/contracts/sse-events.md` and `specs/003-thinking-answer-bubbles/contracts/sse-thinking-event.md`.
- `DELETE /api/chat/{conversationId}`: clears that conversation's memory. This backs the "New chat" action.

## Constraints that shape the code

- The Google AI Studio API key lives only in the backend. It is read from `.env` at the project root as `GOOGLE_API_KEY`, and it must never reach the frontend, API responses, or logs.
- `.env` is git-ignored (see `.gitignore`). Commit `.env.example` with placeholder values instead.
- `.env` is loaded with `spring.config.import` (see `backend/src/main/resources/application.properties`). The Spring AI path is the Google GenAI starter, with the OpenAI-compatible endpoint as fallback. Both decisions are recorded in `prd.md` sections 7 and 10. Gemma's acceptance through the starter is still unverified until the live smoke test passes.
- The model name (`gemma-4-26b-a4b-it`) is set in application properties, not hardcoded.
- Set timeouts on provider calls. Map provider failures (unavailable, timeout, rate limit) to friendly messages that the UI can show with a retry option.
- Latency target: first token visible within about 2 seconds under normal conditions.

## Thinking (model reasoning) architecture

- Reasoning is requested per call with `GoogleGenAiChatOptions.builder().includeThoughts(enabled)`, passed to `ChatClient` with `.options(...)` in `ChatService`. The value comes from `support.reply.thinking.enabled`, which defaults to `true`.
- `ChatService` streams with `.stream().chatResponse()`, not `.content()`. It iterates every `Generation` and routes each part on its `isThought` metadata. Thought parts become `thinking` events. Other parts become `token` events. With the setting `false`, thought parts are dropped on the server and never sent.
- Thinking is never written to chat memory, and never sent back to the model on later turns (constitution IV, spec FR-032). `ChatService` owns memory. There is no `MessageChatMemoryAdvisor`. After a normal completion it writes exactly the user message and the answer text (non-thought parts). A failed or cancelled turn writes nothing.
- A reply with no answer text ends in `error` with `INTERNAL_ERROR`, not `done`, and writes nothing to memory (spec FR-047).
- Model override rule (research R-4): a raw `ChatModel` call with `GoogleGenAiChatOptions.builder()` must also call `.model(<configured model name>)`. Otherwise the options builder's default model replaces `gemma-4-26b-a4b-it` (measured: a 404 on `gemini-2.5-flash`). `ChatClient` merges per-request options onto the configured defaults, so chat calls made through `ChatClient` do not need `.model(...)`.
- `spring.ai.google.genai.chat.max-output-tokens=2048`. Thought tokens count toward this cap. At 1024, a long answer was cut to 20 tokens after 1000 thought tokens (research R-3). Do not set `thinkingBudget` or `thinkingLevel` for this model: `thinkingBudget` is rejected with 400 (research R-1).
- `includeThoughts(false)` does not stop Gemma from reasoning (research R-6). Disabling thinking hides the reasoning from the customer. It does not reduce the time to the first answer text.

## Scope

- In scope (MVP): streamed multi-turn chat, persona and guardrails, new chat, error states, and user auth (email and password sign-up, sign-in, sign-out, session persistence, per-user conversation ownership and rate limits). Auth details are in `002-prd-user-auth.md`.
- Out of scope for now: social login, SSO, MFA, roles or teams, admin UI, live account or billing lookups, human handoff or ticketing, RAG over docs, persistent chat history. Don't build these unless asked.
- The assistant must not invent account-specific data, pricing, or policies.

## Config notes

- `.mcp.json` reads the GitHub bearer token from `${GITHUB_TOKEN}`. Keep the token in the environment, and don't copy it into any other file.

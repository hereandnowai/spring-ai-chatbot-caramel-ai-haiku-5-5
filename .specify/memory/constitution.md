<!--
SYNC IMPACT REPORT (temporary scratch for human review; remove before committing)

Version change: 2.1.0 → 2.2.0
Bump rationale: MINOR. Resolves TODO(USER_STORE) by recording PostgreSQL 17 as the durable store,
adds technology constraints (Flyway-only schema, database settings from .env, Testcontainers),
records the session, lifetime, and sign-up decisions in Principle VI, adds a Docker requirement to
Development Workflow, and adds "Password reset by email (future)" to the out-of-scope list. No
principle or governance rule is removed or redefined. The existing API contract is unchanged.

Principle changes:
  - I. Scope Discipline → modified. Out-of-scope list gains "Password reset by email (future)".
    Password reset is out of scope for the 002 iteration.
  - II. Secrets Stay in the Backend → unchanged. DB_PASSWORD falls under its existing rules.
  - III. Grounded Support Persona → unchanged.
  - IV. Resilient, Streamed Provider Calls → unchanged.
  - V. Layered, Configuration-Driven Design → unchanged.
  - VI. Authenticated Access and Account Security → modified. The open store TODO is resolved
    (PostgreSQL 17). Added: session is a server-side servlet session carried by the HttpOnly cookie
    (no JWT); lifetime is 8 hours idle and 7 days absolute; password reset is out of scope; baseline
    bot sign-up mitigation is a per-IP sign-up limit of 5 per hour; email verification and CAPTCHA
    stay out of scope and MUST be revisited before any public deployment with open registration.

Section changes:
  - Technology and Configuration Constraints → modified. TODO(USER_STORE) bullet resolved. Added:
    PostgreSQL 17 in every environment (pgvector/pgvector:pg17 image, compose.yaml for local
    development, Testcontainers for tests); H2 and other embedded databases forbidden; Flyway-only
    schema under backend/src/main/resources/db/migration with Hibernate DDL and library schema
    auto-initialization off; DB_URL, DB_USERNAME, and DB_PASSWORD from .env with .env.example
    placeholders.
  - Development Workflow and Quality Gates → modified. Added: backend tests need a running Docker
    engine (Testcontainers); CLAUDE.md MUST say so and list the docker compose commands.
  - Governance → unchanged.

Renamed principles: none. Removed sections: none. Added sections: none.

Follow-ups (outside this command's write scope; not edited here):
  - 002-prd-user-auth.md section 13 (Open Questions) MUST be closed or rewritten:
      * User store: PostgreSQL 17 everywhere, Flyway, no embedded database. Who hosts it is still
        open.
      * Session mechanism: server-side servlet session with HttpOnly cookie, no JWT. Decided.
      * Session lifetime: 8 hours idle, 7 days absolute. Decided.
      * Password reset: moved to out of scope as "Password reset by email (future)".
      * Open registration, email verification, CAPTCHA: still open. Per-IP sign-up limit of 5 per
        hour is the baseline. Revisit before public deployment.
      * Social login, anonymous trial, and conversation ownership on restart remain open.
  - CLAUDE.md MUST be updated: backend tests need a running Docker engine (Testcontainers). List the
    docker compose commands for the local PostgreSQL 17 service. Describe the Flyway migration
    location and the .env DB_* settings. Its Config notes and Planned architecture must not
    contradict this constitution.
  - .env.example MUST gain placeholders for DB_URL, DB_USERNAME, and DB_PASSWORD. It currently holds
    only GOOGLE_API_KEY.
  - Implementation prerequisites, not yet present in the repository: compose.yaml at the repository
    root, backend/src/main/resources/db/migration/ with V1__ migration, and application properties
    that turn off Hibernate DDL and SQL schema initialization.
  - specs/002-user-auth/research.md A-9 (User store) conflicts with this amendment. It chooses
    embedded H2 for development and tests, schema.sql with CREATE TABLE IF NOT EXISTS, and no
    migration tool. It MUST be rewritten to PostgreSQL 17 with Flyway and Testcontainers. The same
    conflict applies to specs/002-user-auth/data-model.md, plan.md (Decisions the user still owns),
    and quickstart.md section 12 (Gate: PostgreSQL). Their AUTH_DB_* variable names must become
    DB_URL, DB_USERNAME, and DB_PASSWORD.
  - specs/002-user-auth/research.md A-1 (session mechanism) and A-7 (session lifetime) already match
    this amendment. No change needed.

Ratification date assumption: 2026-11-14, the date of first adoption (carried over from 2.1.0).
-->

# Caramel AI Tech Support Chat Assistant Constitution

## Core Principles

### I. Scope Discipline

The MVP scope is defined by `001-prd.md` Section 4, as extended by `002-prd-user-auth.md`. The MVP
MUST include: streamed multi-turn chat, persona and guardrails, a new-chat reset, error states with
retry, and user authentication (sign-up, sign-in, sign-out, session persistence, and per-user access
control) as specified in `002-prd-user-auth.md`.

The following are out of scope and MUST NOT be built unless the user explicitly requests them in
the current task:

- Live account or billing lookups.
- Linking a chat user to a Caramel AI platform account, API keys, or billing data.
- Human agent handoff or ticketing.
- RAG over company documents.
- Persistent chat history across sessions.
- Social login, single sign-on, or enterprise identity (SAML, SCIM).
- Multi-factor authentication.
- Roles, permissions, teams, or organization accounts.
- An admin UI for managing users.
- Password reset by email (future).

**Rationale**: Fixed scope keeps the MVP shippable and prevents speculative infrastructure. Auth is
the one exclusion reversed in v2.0.0, and only for the scope in `002-prd-user-auth.md`.

### II. Secrets Stay in the Backend

All secrets MUST be read by the backend only. This includes the Google AI Studio key
(`GOOGLE_API_KEY`), any session signing key, any database credentials (`DB_PASSWORD`), and any SMTP
credentials. The backend loads them from a `.env` file at the project root at startup, or from the
shell or container environment.

- No secret MUST appear in frontend code, API responses, logs, error messages, or
  browser-visible network traffic. The session cookie is the only credential the browser receives.
- Passwords, session identifiers, and reset tokens MUST NOT appear in frontend code, logs, or API
  responses (see Principle VI).
- `.env` MUST be git-ignored and MUST NOT be committed.
- `.env.example` MUST be committed with a placeholder value for every secret, for example
  `GOOGLE_API_KEY=your-key-here`.
- Source code MUST NOT hardcode any secret.
- The production frontend build MUST pass `npm run verify:no-secrets`.

**Rationale**: The PRD success criteria require that the key never be visible in client code or
traffic. A leaked key cannot be cleanly removed from version history.

### III. Grounded Support Persona

The assistant MUST respond as Caramel AI technical support. Its scope is LLM inferencing: API
usage, model selection, errors, rate limits, latency, billing questions, and integration issues.

- Requests unrelated to that scope MUST be declined politely and redirected to in-scope help.
- The assistant MUST NOT invent account-specific data, pricing, quotas, SLAs, or policies.
- When the assistant lacks reliable information, it MUST say so and point the customer to official
  Caramel AI documentation or the support channel they already use.
- Persona, scope, and guardrail rules MUST live in the backend system prompt. The UI MUST NOT
  alter them.
- Model thinking (Principle IV) is shown to customers. The rules in this principle MUST apply to
  thinking as well as to answers. The system prompt MUST NOT contain anything that would be unsafe
  to show, such as secrets or internal-only business rules, because reasoning can echo it.

**Rationale**: A general-purpose LLM fabricates confident answers about pricing and account facts
unless explicit guardrails forbid it. Fabricated billing information damages customer trust.
Thinking is a second output channel the customer reads, so it needs the same guardrails.

### IV. Resilient, Streamed Provider Calls

- Assistant replies MUST be streamed from the backend to the client over Server-Sent Events (SSE)
  and rendered token by token.
- The first token SHOULD be visible within approximately 2 seconds under normal conditions.
- Every call to the model provider MUST have an explicit timeout set in configuration.
- Provider failures (unavailable service, timeout, rate limit) MUST be mapped to friendly,
  non-technical messages. Raw provider errors MUST NOT reach the user.
- When the backend or model is unavailable, the UI MUST show an error state with a retry action.
- Sign-in, sign-out, and session restore MUST NOT depend on the model provider. They MUST keep
  working when the provider is unavailable.
- When a session expires during a chat, the UI MUST keep the unsent draft, ask the user to sign in
  again, and let the user resend the message after signing in.
- The backend MAY request the model's reasoning ("thinking"). When it does, thinking MUST be
  streamed as its own SSE event type named `thinking`. Thinking MUST NEVER be mixed into `token`
  (answer) events.
- The UI MUST render thinking in a separate bubble above the answer bubble. The thinking bubble MUST
  be visually distinct and collapsible with an accessible toggle. It MUST NOT be announced by
  screen readers while it streams.
- Thinking MUST NOT be written to chat memory and MUST NOT be sent back to the model on later
  turns. Only the user's message and the final answer text are remembered.
- Thinking MUST be controlled by configuration, `support.reply.thinking.enabled`, which defaults
  to `true`. With it set to `false`, the chat MUST behave exactly as it did before thinking was
  added.
- The first-token latency target applies to the first visible output, whether that output is
  thinking or answer text.

**Rationale**: Streaming is the main mechanism for perceived latency. Explicit timeouts prevent
hung sessions and unbounded waits. Auth that depends on the provider would lock users out during
provider outages. Thinking is kept out of `token` events and out of memory so the answer stream
and the conversation history contain only what the customer reads as the reply.

### V. Layered, Configuration-Driven Design

- The backend MUST keep these layers separate:
  - Controller: HTTP and SSE endpoints.
  - Service: ChatClient orchestration, system prompt, and conversation handling.
  - Spring AI configuration: model, API key binding, and chat memory.
  - Authentication: security configuration, user service, and auth controller.
- Controllers MUST NOT call the model directly.
- The chat service MUST receive only the authenticated user ID. It MUST NOT depend on how
  authentication is implemented.
- The model name `gemma-4-26b-a4b-it` MUST be set in application properties and MUST NOT be
  hardcoded.
- Conversation memory MUST use Spring AI chat memory, held in process memory and keyed by the
  authenticated user ID and the client-supplied `conversationId`. Conversation memory and
  conversation ownership bindings MUST NOT be written to disk or a database in the MVP.
- The API contract MUST match `001-prd.md` Section 8, as extended by `002-prd-user-auth.md`
  Section 9. `POST /api/chat` with body `{ conversationId, message }` returns an SSE stream.
  `DELETE /api/chat/{conversationId}` clears that conversation's memory. Both require an
  authenticated session. Any change to the contract MUST update the PRD first.
- The SSE stream carries `token` events (answer text) and `thinking` events (model reasoning,
  Principle IV). `001-prd.md` Section 8 and `specs/001-tech-support-chat/contracts/sse-events.md`
  MUST be updated to include the `thinking` event before implementation begins.

**Rationale**: Separating layers keeps the persona, the model choice, and the auth mechanism
independently changeable. Externalized configuration lets the model be swapped without code
changes.

### VI. Authenticated Access and Account Security

- Every chat endpoint MUST require an authenticated session. An unauthenticated call MUST return
  `401`. This MUST be enforced on the backend. Hiding the UI is not sufficient.
- Passwords MUST be stored only as hashes from a slow, salted, adaptive algorithm (bcrypt or
  Argon2, through Spring Security's `PasswordEncoder`). Plain-text passwords MUST NOT be stored,
  logged, or returned.
- Passwords MUST be 12 to 128 characters. Composition rules MUST NOT be imposed. Passwords on a
  common-password list MUST be rejected.
- The authenticated session MUST be a server-side servlet session. Its credential MUST be carried
  in an `HttpOnly`, `Secure`, `SameSite=Lax` (or stricter) cookie that holds only the session
  identifier. JSON Web Tokens (JWTs) MUST NOT be used for sessions. Session tokens MUST NOT be
  stored in `localStorage` or `sessionStorage`. The `Secure` flag MAY be relaxed for local HTTP
  development, by configuration only.
- A session MUST expire after 8 hours of inactivity (idle limit) and 7 days after sign-in (absolute
  limit), whichever comes first.
- Because sessions are cookie-based, state-changing requests (`POST`, `DELETE`) MUST carry a valid
  CSRF token. A missing or invalid token MUST return `403`.
- Sign-in failures MUST return the same message for an unknown email and for a wrong password.
  Sign-in and sign-up attempts MUST be rate limited per client IP address and per account. Failed
  sign-ins MUST trigger a lockout or increasing delay.
- Baseline bot sign-up mitigation for this iteration is a per-IP sign-up limit of 5 per hour.
  Email verification and CAPTCHA are out of scope for this iteration. They MUST be revisited before
  any public deployment with open registration.
- Chat usage MUST be rate limited per authenticated user, not per IP address.
- A conversation MUST be bound to the user who first used its `conversationId`. Any other user's
  request for that conversation MUST return `404`, not `403`, so the response does not reveal that
  the ID exists.
- Logs MUST NOT contain passwords, session identifiers, or reset tokens. Email addresses MAY be
  logged only for security events. Password reset is out of scope for this iteration (Principle I).
  If password reset is later delivered, reset tokens MUST be single-use and time-limited.
- User accounts MUST persist across backend restarts in PostgreSQL 17, as set in Technology and
  Configuration Constraints.
- Before merge, automated tests MUST cover: `401` for unauthenticated calls to both chat endpoints;
  `404` for cross-user read, continue, and delete; password storage as a hash only; and the session
  cookie's `HttpOnly` flag.

**Rationale**: Anonymous access let anyone with a `conversationId` read or delete that
conversation, and let anonymous callers consume the provider quota. Per-user limits remove the
shared-NAT penalty of per-IP limits. Generic sign-in errors prevent account enumeration. A
server-side session can be ended at once on sign-out, which a stateless JWT cannot. The idle and
absolute limits bound how long a stolen cookie stays useful.

## Technology and Configuration Constraints

- Backend: Java with Spring Boot, Spring AI, and Spring Security.
- Frontend: React with TypeScript, as a single-page application.
- Model: `gemma-4-26b-a4b-it`, served by Google AI Studio. Using any other model requires amending
  this constitution.
- The Spring AI integration path (Google GenAI starter or OpenAI-compatible endpoint), the
  `.env` loading mechanism, and the exact API key variable name MUST be decided and recorded in
  `001-prd.md` before the model is wired into the application.
- Provider connect and response timeouts MUST be set in application properties.
- Chat memory and conversation ownership bindings are process-local. A server restart clears them.
  This is an accepted MVP limitation, not a defect.
- User accounts are the one durable data store in the MVP. They MUST persist across restarts
  (Principle VI).
  - The store is PostgreSQL 17 in every environment. Local development runs it from `compose.yaml`
    at the repository root, using the image `pgvector/pgvector:pg17`, so later features can use the
    vector extension without changing images.
  - Automated tests MUST use Testcontainers with the same image.
  - H2 and other embedded databases MUST NOT be used.
- The database schema MUST be created and changed ONLY by versioned Flyway migrations in
  `backend/src/main/resources/db/migration` (`V1__...`, `V2__...`). Hibernate DDL auto-generation
  and library schema auto-initialization (for example, `spring.jpa.hibernate.ddl-auto` and
  `spring.sql.init`) MUST be turned off.
- Database connection settings MUST come from `.env` as `DB_URL`, `DB_USERNAME`, and `DB_PASSWORD`,
  as Principle II requires for secrets. `.env.example` MUST contain a placeholder for each.

## Development Workflow and Quality Gates

- A root `.gitignore` MUST exist before the first commit, and it MUST exclude `.env`.
- `.mcp.json` MUST NOT contain literal credentials. It MUST reference an environment variable
  instead, and that token MUST NOT be copied into any other file.
- Any change to the system prompt, persona, or guardrails MUST be verified against Principle III
  with at least two prompts: one off-topic request and one question about pricing or account
  data that the assistant has no source for.
- Any change to authentication, sessions, or conversation ownership MUST include the automated
  tests listed in Principle VI.
- Backend tests MUST run with a Docker engine available, because Testcontainers starts PostgreSQL 17
  for them. `CLAUDE.md` MUST state this and MUST list the `docker compose` commands for the local
  database.
- Pull requests MUST state how the change was verified.
- Before any public deployment, rate limiting and abuse protection for the chat and auth endpoints
  MUST be decided and implemented. Per-user chat limits and per-IP plus per-account sign-in and
  sign-up limits form the baseline. Bot sign-up mitigation (stricter sign-up limits, email
  verification, or CAPTCHA) MUST be decided before public deployment with open registration.
- Once the Spring Boot and React projects are scaffolded, `CLAUDE.md` MUST be updated with the real
  build, lint, and test commands, including how to run a single test. Until then, no build or test
  commands may be assumed.

## Governance

This constitution supersedes other practices in this repository where they conflict.
`001-prd.md` and `002-prd-user-auth.md` are the sources of truth for scope and design. `CLAUDE.md`
provides runtime guidance for agents and MUST NOT contradict this constitution.

**Amendment procedure**: An amendment is a change to this file. It MUST include an updated Sync
Impact Report, a stated rationale, and the version bump type. It requires maintainer approval
before merge. Any PRD change that alters a principle MUST be made in the same change.

**Versioning policy** (semantic versioning):
- MAJOR: removing or redefining a principle or governance rule in a backward-incompatible way.
- MINOR: adding a principle or section, or materially expanding guidance.
- PATCH: clarifications, wording, typo fixes, and non-semantic refinements.

**Compliance review**: Every pull request and code review MUST verify compliance with Principles
I through VI and with the Technology and Quality Gates sections. Each violation MUST be fixed, or
waived in the pull request with a recorded reason. Any complexity beyond the PRDs MUST be justified
in writing.

**Version**: 2.2.0 | **Ratified**: 2026-11-14 | **Last Amended**: 2026-11-28

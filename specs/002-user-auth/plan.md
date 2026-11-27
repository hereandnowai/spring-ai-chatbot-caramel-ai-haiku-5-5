# Implementation Plan: User Authentication for the Caramel AI Tech Support Chat

**Branch**: `002-user-auth` (feature folder; the repository is on `main`) | **Date**: 2026-11-28 (refresh of the 2026-11-21 plan) | **Spec**: [spec.md](spec.md)

**Input**: Feature specification from `/specs/002-user-auth/spec.md`, built on `002-prd-user-auth.md`

## Summary

Require sign-in before anyone can use the chat. A visitor registers or signs in with an email address and a password. The backend keeps the signed-in user in a server-side session, carried by an `HttpOnly` cookie, and protects every state-changing call with a CSRF token. Accounts are stored in PostgreSQL 17. Each conversation is bound to the user who first used its identifier, and chat memory is kept per user. The chat message limit moves from per-address to per-user, and sign-in and sign-up get their own per-address and per-account limits.

Technical approach, with the reasoning in [research.md](research.md):

- **Spring Security 7.1.1** (managed by Boot 4.1.1) provides the filter chain, CSRF, session handling, and logout (A-2, A-6).
- **Server-side session cookie**, 8 hours idle and 7 days absolute (A-1, A-7). Cookie attributes are `HttpOnly`, `SameSite=Lax`, and `Secure` by default, with a documented local override (A-8).
- **Argon2id** password hashing through the delegating encoder, because the policy allows 128 characters and bcrypt reads only 72 bytes (A-3).
- **Accounts in PostgreSQL 17**, accessed with `JdbcClient` and created by a Flyway migration. Development runs PostgreSQL from `compose.yaml`, and tests run it through Testcontainers with the same image (A-9, A-19).
- **Ownership**: `ConversationRegistry` records an owner. A foreign user gets `404`. Memory is keyed by user and conversation (A-10).
- **Rate limits**: a shared sliding-window limiter for per-user chat, per-address sign-in and sign-up, and per-email sign-up. A small throttle slows repeated failed sign-ins per account (A-11, A-12).
- **Frontend**: an auth state and three new screens, with no router library. The chat stays mounted when a session expires, so the user keeps the transcript and the unsent text (A-18).
- **Password reset is out of scope for this iteration** (A-17, spec 2026-11-28 clarification, Constitution Principle I).

### What changed from the 2026-11-21 plan

- **Store**: H2 and the `schema.sql` setup are gone. PostgreSQL 17 is the store in every environment, with Flyway migrations (Constitution v2.2.0). Connection settings are `DB_URL`, `DB_USERNAME`, and `DB_PASSWORD` from `.env`.
- **Dependencies**: Flyway's Boot 4 starter replaces `flyway-core`. Testcontainers is added for tests. `spring-boot-starter-mail` is removed with password reset.
- **Password reset**: removed from the plan, the contract, and the data model. A future note stays in research A-17.
- **Per-email sign-up limit**: 5 per hour per normalized email. The spec's 2026-11-28 clarification requires it, and the earlier plan missed it (A-11).
- **Error bodies**: auth errors use the existing `ApiError` record with an optional `field`, not a separate `AuthApiError` (A-13).
- **Frontend**: `apiFetch` is replaced by one CSRF helper in `authClient.ts`. `UserBar` is `AccountHeader`. `SessionExpiredDialog` is a `<dialog>` in `ChatWindow`. Reset forms are gone.
- **Gate**: the store decision is recorded in the PRD by the first implementation task, which also updates sections 8, 9, and 13.

### Spec correction carried forward

The 2026-11-21 spec correction stands: FR-018 and User Story 4 say that histories never mix, because a refused user never gets a history (FR-017, Constitution VI). It is recorded in the spec's Clarifications section. Password reset was moved to "Out of scope (future)" on 2026-11-28.

## Technical Context

**Language/Version**: Java 21 (installed: OpenJDK 21.0.13); TypeScript 5.x on Node 22 (installed: v22.22.2).

**Primary Dependencies**:
- Backend, existing: Spring Boot 4.1.1, Spring AI 2.0.1, `spring-boot-starter-webmvc`, `spring-boot-starter-validation`.
- Backend, new (research A-2; Boot manages every version except bcprov):
  - Main: `spring-boot-starter-security`, `spring-boot-starter-jdbc`, `spring-boot-starter-flyway`, `org.flywaydb:flyway-database-postgresql`, `org.postgresql:postgresql` (runtime), `org.bouncycastle:bcprov-jdk18on:1.87` (pinned, Argon2), `spring-boot-docker-compose` (optional, development only).
  - Test: `spring-boot-starter-security-test`, `spring-boot-testcontainers`, `org.testcontainers:testcontainers-postgresql`, `org.testcontainers:testcontainers-junit-jupiter`.
- Frontend: no new dependencies. React 19, Vite, Vitest, React Testing Library, as before.

**Storage**:
- PostgreSQL 17 (`pgvector/pgvector:pg17`) for user accounts only, through `JdbcClient`. The schema changes only through Flyway migrations in `backend/src/main/resources/db/migration`.
- In process memory, lost on restart: sessions, conversation ownership, chat memory, login throttle, and rate-limit windows (Constitution V and VI).

**Testing**:
- Backend: JUnit 5, Spring Boot Test, MockMvc with `spring-boot-starter-security-test`, Reactor `StepVerifier`, and one shared Testcontainers PostgreSQL 17 for the whole run (A-19). Docker must be running.
- Frontend: Vitest and React Testing Library.
- The four tests required by Constitution VI are listed in [quickstart.md](quickstart.md), step 4.

**Target Platform**: Linux server (JVM) plus a static browser bundle. Local development on macOS with Docker Desktop.

**Project Type**: Web application (backend and frontend).

**Performance Goals**: Sign-in completes within about 1 second including hashing (SC-004). First chat token within 2 seconds, unchanged (SC-005). One password hash about 250 ms or less on the target machine (to be measured, research A-3).

**Constraints**:
- No secret, password, session identifier, CSRF token, or database password in logs, in responses other than the cookie, or in the frontend bundle (FR-005, FR-013, FR-024).
- No credential in `localStorage` or `sessionStorage` (Constitution VI, enforced by the secret scan).
- The chat service receives only the user ID and does not import Spring Security (Constitution V).
- Chat memory and ownership bindings are not persisted (Constitution V).
- Authentication must not depend on the model provider (FR-028).

**Scale/Scope**: MVP, single instance. Sessions, throttles, rate-limit windows, and ownership are per instance. Running several instances would need a shared session store and shared limiters. That is out of scope.

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-checked after Phase 1 design. Constitution v2.2.0 (amended 2026-11-28).*

| # | Principle / rule | Pre-research | Post-design | How the plan satisfies it |
|---|------------------|--------------|-------------|---------------------------|
| I | Scope Discipline | PASS | PASS | Only the in-scope list of `002-prd-user-auth.md` is built. Not built: password reset (future, Principle I), social login, MFA, roles, admin UI, account deletion, profile screens, email verification, CAPTCHA. |
| II | Secrets stay in the backend | PASS | PASS | `DB_PASSWORD` and `POSTGRES_PASSWORD` come from `.env` (git-ignored), with placeholders in `.env.example`. No session signing key, because sessions are server-side. Tests fail if a password, session ID, or generated password appears in logs (A-15, A-16). The secret scan is extended (A-16). |
| III | Grounded persona | PASS | PASS | The system prompt, persona, and guardrails are untouched. |
| IV | Resilient streamed calls | PASS | PASS (one gate) | Sign-in, sign-out, and session restore never call the provider (FR-028). A session that expires keeps the draft and transcript (A-18). Streamed replies and timeouts are unchanged. A session that ends during a reply has a gate (A-14, quickstart step 15). |
| V | Layered, configuration-driven design | PASS | PASS | New `auth` package with its own controller, service, and repository. `chat` receives a user ID string and has no Spring Security import, enforced by `ChatLayerHasNoSecurityImportsTest`. Model name unchanged. Memory stays in process, keyed by user and conversation. The contract change is recorded in the PRD by task 1 before any code. |
| VI | Authenticated access and account security | PASS | PASS | Every chat endpoint requires a session (`401`). Argon2id hashes only. 12 to 128 characters with a common-password check and no composition rules. `HttpOnly`, `Secure`, `SameSite=Lax`, with relaxation by configuration only. CSRF token on `POST` and `DELETE` (`403`). Same message for unknown email and wrong password. Per-address and per-account limits with increasing delay. Per-user chat limit. Foreign conversations return `404`. Accounts persist in PostgreSQL 17. |
| Tech | Technology constraints | PASS | PASS | Java, Spring Boot, Spring AI, Spring Security. React and TypeScript single-page app. Model unchanged. |
| Tech | Store recorded in `002-prd-user-auth.md` before implementation | **OPEN** | **OPEN** | Constitution v2.2.0 records PostgreSQL 17, but PRD section 13 still lists the store as open. Satisfied by **task 1**, the first implementation step, which edits PRD sections 8, 9, and 13. |
| Tech | Schema only through Flyway; `spring.sql.init` off; no H2 | PASS | PASS | `V1__create_users.sql`. `spring.sql.init.mode=never`. No JPA, so no Hibernate DDL. No H2 in `pom.xml`. |
| Tech | Database settings from `.env` as `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | PASS | PASS | Read through `spring.config.import` and `${DB_*:default}` in `application.properties`. Placeholders in `.env.example`. |
| Workflow | Auth changes include the automated tests in Principle VI | PASS | PASS | The four required tests plus the extra tests in research A-19. |
| Workflow | Rate limiting and abuse protection decided before public deployment | PASS (baseline) | OPEN (partial) | Implemented: per-user chat, per-address and per-email sign-up, per-address sign-in, per-account throttle (A-11, A-12). Open, and needed before public open registration: email verification or CAPTCHA (see Decisions the user owns). |
| Workflow | Backend tests need Docker, and `CLAUDE.md` says so and lists the compose commands | OPEN | OPEN | Final task (CLAUDE.md update). |
| Workflow | `.env.example` has a placeholder for every secret | OPEN | OPEN | Task 2. |
| Workflow | `CLAUDE.md` updated with real commands | OPEN | OPEN | Final task. Checks the architecture and config notes against Constitution v2.2.0. |
| Workflow | `.gitignore` excludes `.env` | PASS | PASS | Existing. No new entry is needed, because there is no file database. |

**Gate result**: no violations. Open items are tasks, not violations: the PRD store decision (task 1), `.env.example` and `CLAUDE.md` (tasks 2 and final), and the bot sign-up decision before public launch (a deployment decision).

### Additions beyond the PRD (justified, not violations)

| Addition | Why needed | Simpler alternative rejected because |
|----------|-----------|--------------------------------------|
| Absolute-session filter (`SessionAbsoluteTimeoutFilter`) | The container tracks idle time only. FR-011 needs a 7-day maximum. | A longer idle limit alone would let an active session live forever. |
| `SlidingWindowLimiter` extracted from `RateLimitFilter` | Four limiters (chat, sign-in and sign-up per address, sign-up per email) need the same logic. | Copying the logic would multiply the code to test. |
| Per-email sign-up limiter (5 per hour) | Spec Assumptions and the 2026-11-28 clarification require it (FR-022). | Without it, one email can be retried from many addresses. |
| Common-password list file | FR-004 needs a list, and an external service adds a privacy and availability risk (A-4). | A hard-coded short list is too small to be useful. |
| `bcprov` dependency (pinned 1.87) | Argon2 in Spring Security needs it (A-3). Boot does not manage it. | bcrypt would need a pre-hash step to honor the 128-character maximum. |
| Optional `field` on `ApiError` | FR-030 requires each validation message next to its field. | Parsing the message text in the frontend would be fragile. |
| Owner-aware idle expiry | The expiry must clear memory under the owner's key (A-10). | Clearing by conversation ID alone would miss the composite key. |

## Kept decisions (restated, not redesigned)

These decisions are unchanged. Full text is in [research.md](research.md).

| ID | Decision in one line |
|----|----------------------|
| A-1 | Server-side servlet session, carried by an `HttpOnly` cookie. In process memory. No JWT. |
| A-3 | Argon2id through Spring Security's delegating `PasswordEncoder` (`{argon2}` prefix), `Argon2PasswordEncoder.defaultsForSpringSecurity_v5_8()`. Implementation needs bcprov. |
| A-4 | Policy: 12 to 128 code points after NFKC normalization. Common-password list of 12+ character entries, bundled in `backend/src/main/resources/auth/common-passwords.txt`. No composition rules. |
| A-5 | CSRF: `csrf.spa()`. `XSRF-TOKEN` cookie readable by the SPA. `X-XSRF-TOKEN` on `POST` and `DELETE`. Missing or wrong token gives `403 CSRF_INVALID`. The client refreshes once with `GET /api/auth/me`. |
| A-6 | JSON `AuthController` with register, login, me, and logout. Explicit `SecurityContext` save and `SessionAuthenticationStrategy` on sign-in. Logout through the filter chain, `204` whether or not a session exists. Register and login are public. |
| A-7 | Idle limit 8 hours (container). Absolute limit 7 days after `signedInAt`, from the injected `Clock`. |
| A-8 | Cookie `HttpOnly`, `SameSite=Lax`, `Secure` from `SESSION_COOKIE_SECURE` (default `true`). `false` documented for local HTTP. |
| A-10 | Owner bound by the first accepted `POST`. Another user's request is `404`. `DELETE` of an unknown identifier is `404`. Memory key `userId:conversationId`. |
| A-11 | Chat 20 per minute per user. Sign-in 10 per minute per address. Sign-up 5 per hour per address and 5 per hour per email (the per-email limit is new in this refresh, see Changed decisions). |
| A-12 | Login throttle per normalized email. After 5 failures in 15 minutes, delay starts at 30 seconds and doubles, capped at 15 minutes. A success clears it. |
| A-13 | Errors through `ApiError` (`code`, `message`, `retryAfterSeconds`, optional `field`). Codes: `UNAUTHENTICATED`, `INVALID_CREDENTIALS`, `EMAIL_UNAVAILABLE`, `WEAK_PASSWORD`, `INVALID_REQUEST`, `RATE_LIMITED`, plus `CSRF_INVALID` and `CONVERSATION_NOT_FOUND` from the chat contract. JSON `401` entry point, never a redirect. `GlobalExceptionHandler` re-throws security exceptions. |
| A-14 | The controller reads the user ID before the stream starts. The reactive pipeline never reads the security context. A test covers a session that ends during a reply. |
| A-15 | Our own `UserDetailsService` bean, so Boot creates no default user. A test fails if the log says "Using generated security password". |
| A-16 | No passwords, session IDs, CSRF tokens, or reset tokens in logs. The secret scan also fails on `localStorage` or `sessionStorage` in `frontend/src`. |
| A-18 | No router. `loading`, `signedOut`, `signedIn`. Chat stays mounted on a `401`, and a native `<dialog>` shows sign-in over it. Switching accounts clears the transcript and restores the unsent text. |

**Changed decisions** (the refresh; each is in research.md with its evidence):

| ID | Change |
|----|--------|
| A-2 | Dependencies rewritten to the Boot 4 starter names. Flyway starter, not `flyway-core`. H2 and mail removed. bcprov pinned to 1.87. |
| A-9 | Store is PostgreSQL 17 in every environment, through `JdbcClient` and Flyway. H2 removed. Compose for development. Settings from `DB_*`. |
| A-11 | Per-email sign-up limit added (required by the spec). Reset paths removed. |
| A-13 | Uses the existing `ApiError` with an optional `field`, instead of a separate `AuthApiError`. |
| A-17 | Password reset deferred. The future note is kept. |
| A-19 | One shared Testcontainers configuration, imported by every full-context test. Affected tests listed. |
| A-5, A-6, A-16, A-18 | Text only: reset references removed. A-5 names `csrf.spa()` (verified). A-18 uses one CSRF helper instead of `apiFetch`. |

## Project Structure

### Documentation (this feature)

```text
specs/002-user-auth/
├── plan.md                           # This file (/speckit-plan refresh output)
├── research.md                       # Phase 0 output (decisions A-1 to A-19)
├── data-model.md                     # Phase 1 output
├── quickstart.md                     # Phase 1 output: validation guide
├── contracts/
│   ├── auth-api.openapi.yaml         # Auth endpoints (no password reset)
│   └── chat-api-auth-changes.md      # Changes to the 001 chat contract
├── checklists/
│   └── requirements.md               # From /speckit-specify
├── spec.md
└── tasks.md                          # Phase 2 output (/speckit-tasks, not created by /speckit-plan)
```

### Source Code (repository root)

New files are marked `+`. Existing files that change are marked `~`.

```text
compose.yaml                                                  + postgres service (pgvector/pgvector:pg17)
.env.example                                                  ~ placeholders: GOOGLE_API_KEY, POSTGRES_*, DB_*, SESSION_COOKIE_SECURE
002-prd-user-auth.md                                          ~ sections 8, 9 and 13 (task 1)
CLAUDE.md                                                     ~ Docker requirement, compose commands, Flyway, DB_* (last task)

backend/
├── pom.xml                                                    ~ dependencies (A-2)
├── src/main/java/ai/caramel/support/
│   ├── auth/                                                  + authentication layer (Constitution V)
│   │   ├── SecurityConfig.java                                + filter chain, csrf.spa(), logout, sessions, UserDetailsService bean (A-15)
│   │   ├── AuthController.java                                + register, login, me, logout
│   │   ├── AuthService.java                                   + sign-up rules, per-email sign-up limit, sign-in, session change
│   │   ├── AuthRequest.java                                   + record for register and login bodies
│   │   ├── AuthenticatedUser.java                             + principal: id and email
│   │   ├── UserRepository.java                                + JdbcClient access to users
│   │   ├── PasswordPolicy.java                                + NFKC, length, common-password list
│   │   ├── LoginThrottle.java                                 + per-email delay after failed sign-ins
│   │   ├── SessionAbsoluteTimeoutFilter.java                  + 7-day limit from signedInAt
│   │   ├── CsrfCookieFilter.java                              + always sets XSRF-TOKEN
│   │   └── JsonSecurityHandlers.java                          + 401 entry point and 403 access-denied handler
│   ├── config/
│   │   ├── AuthProperties.java                                + support.auth.* limits, delays, lifetimes
│   │   └── SupportProperties.java                             (unchanged)
│   ├── chat/
│   │   ├── ChatService.java                                   ~ stream(userId, conversationId, message); clear(userId, conversationId)
│   │   ├── ConversationRegistry.java                          ~ owner binding, atomic first use; idle entries carry the owner
│   │   ├── ConversationNotFoundException.java                 + maps to 404
│   │   ├── ConversationExpiryTask.java                        ~ clears memory under the owner's key
│   │   └── ChatErrorCode.java                                 ~ adds UNAUTHENTICATED, CSRF_INVALID, CONVERSATION_NOT_FOUND, INVALID_CREDENTIALS, EMAIL_UNAVAILABLE, WEAK_PASSWORD
│   └── web/
│       ├── ChatController.java                                ~ reads the user ID before the stream, passes it on; DELETE 404
│       ├── ApiError.java                                      ~ optional field, omitted when unset
│       ├── RateLimitFilter.java                               ~ keys by user ID, uses SlidingWindowLimiter
│       ├── AuthRateLimitFilter.java                           + per-address limits on login and register
│       ├── SlidingWindowLimiter.java                          + extracted from RateLimitFilter
│       └── GlobalExceptionHandler.java                        ~ 404 mapping, re-throws security exceptions
├── src/main/resources/
│   ├── application.properties                                 ~ datasource, Flyway, Compose, session cookie, support.auth.*
│   ├── db/migration/V1__create_users.sql                      + users table (data-model.md)
│   └── auth/common-passwords.txt                              + common passwords of 12+ characters, with source and licence
└── src/test/java/ai/caramel/support/
    ├── TestcontainersConfiguration.java                       + shared PostgreSQL 17 (A-19)
    ├── AuthTestSupport.java                                   + signs a request in as a user; adds the CSRF token
    ├── auth/                                                  + AuthControllerTest, PasswordEncoderTest, PasswordPolicyTest,
    │                                                            UserRepositoryTest, LoginThrottleTest, SessionCookieTest,
    │                                                            SessionExpiryTest, CsrfTest, AuthLogLeakTest, NoGeneratedPasswordTest
    ├── chat/                                                  + ConversationOwnershipTest, ChatLayerHasNoSecurityImportsTest
    │                                                          ~ ChatServiceStreamTest, ChatServiceFailureTest, ChatServiceThinkingTest,
    │                                                            ConversationIsolationTest, MemoryWindowTest, ConversationExpiryTest
    ├── web/                                                   + ChatEndpointsAuthTest, AuthRateLimitFilterTest
    │                                                          ~ ChatControllerStreamTest, ClearConversationTest, ConversationBusyTest,
    │                                                            RateLimitFilterTest, StreamingFlushTest, ApiKeyLeakTest
    └── live/                                                  ~ ProviderSmokeIT, ThinkingSmokeIT, GuardrailEvalIT (import, user ID)

frontend/
├── scripts/verify-no-secrets.mjs                              ~ also fails on localStorage or sessionStorage in src/
├── src/
│   ├── auth/
│   │   ├── AuthProvider.tsx                                   + status (loading, signedOut, signedIn), user email, useAuth
│   │   └── authClient.ts                                      + register, login, logout, me; CSRF helper; SessionExpiredError
│   ├── components/
│   │   ├── SignInForm.tsx, SignUpForm.tsx                     + labeled fields, field errors, retry time
│   │   ├── AccountHeader.tsx                                  + shows the email and "Sign out"
│   │   ├── Composer.tsx                                       ~ accepts a restored draft
│   │   └── ChatWindow.tsx                                     ~ header gets AccountHeader; sign-in dialog over the kept chat
│   ├── api/
│   │   ├── chatClient.ts                                      ~ CSRF header, 401 to SessionExpiredError, 403 refresh once, 404
│   │   └── errorMessages.ts                                   ~ six new messages (the typed record enforces them)
│   ├── hooks/useChat.ts                                       ~ sessionExpired state, retry after sign-in, reset
│   ├── types/chat.ts                                          ~ six error codes; ApiError.field
│   └── App.tsx                                                ~ AuthProvider; busy indicator, sign-in or sign-up, or chat
└── tests/
    ├── auth/                                                  + authClient, AuthProvider
    ├── components/                                            + SignInForm, SignUpForm, AccountHeader, sign-in dialog
    └── hooks/useChat.session.test.tsx                         ~ extended; existing chat tests keep passing
```

**Structure Decision**: The existing web-application layout (`backend/`, `frontend/`) is kept. Authentication is a new `auth` package beside `chat`, `web`, and `config`, so Constitution V's layer separation holds. The chat service takes a user ID string and has no dependency on how that ID was obtained. `AuthRateLimitFilter` stays in `web`, beside the other limiter, so the `auth` package only holds security and account code. The `auth` package adds three small classes beyond the layout named in the refresh request (`CsrfCookieFilter`, `JsonSecurityHandlers`, `AuthRequest`).

## Implementation Order (input to `/speckit-tasks`)

Phases follow the user-story priorities. Each phase ends with its tests passing. **Task 1 is the first task and blocks everything else.**

| Phase | Task | Content | Stories | Notes |
|-------|------|---------|---------|-------|
| 0. Gate | **1 (first)** | Edit `002-prd-user-auth.md`. **Section 13**: close the store question (PostgreSQL 17 in every environment through Flyway; Compose for development; Testcontainers for tests), the session mechanism (server-side cookie), the session lifetime (8 hours idle, 7 days absolute), and password reset (deferred, out of scope). Keep open: who hosts production PostgreSQL; open registration, email verification, and CAPTCHA before public deployment; social login. Conversation ownership on restart is accepted. **Section 8**: the user store is PostgreSQL 17 through `JdbcClient`, not JPA or an embedded database. Dev setup uses `compose.yaml`. **Section 9**: remove the two password-reset rows, and record the contract changes in [chat-api-auth-changes.md](contracts/chat-api-auth-changes.md). | | Blocks all. Constitution V (contract change) and VI (store) require the PRD first. Gate passes when the PRD matches Constitution v2.2.0. |
| 0. Gate | 2 | `pom.xml` dependencies (A-2). `compose.yaml`. `application.properties` (datasource, Flyway, `spring.docker.compose.file=../compose.yaml`, `lifecycle-management=start-only`, `spring.sql.init.mode=never`, session cookie, `support.auth.*`). `.env.example` placeholders. `V1__create_users.sql`. Verify with `mvn -q -B -DskipTests package`. | | Quickstart steps 2 and 3. |
| 1. Foundation | 3 | `UserRepository` (`JdbcClient`), `PasswordPolicy` (NFKC, length, common list), delegating encoder with Argon2id. Tests: `PasswordEncoderTest` (the 128-character round trip, quickstart step 4), `PasswordPolicyTest`, `UserRepositoryTest`. | | Existing tests unchanged. |
| 1. Foundation | 4 | `SecurityConfig`: filter chain, `csrf.spa()`, `CsrfCookieFilter`, `JsonSecurityHandlers` (401 and 403), logout, `UserDetailsService` bean (A-15), session settings. `AuthenticatedUser`. `ApiError.field`. `ChatErrorCode` additions and status mapping. `GlobalExceptionHandler` re-throws. Tests: `ChatEndpointsAuthTest`, `CsrfTest`. | | Quickstart step 6 gate (cookies). |
| 1. Foundation | 5 | `TestcontainersConfiguration` (A-19). `AuthTestSupport`. Add `@Import(TestcontainersConfiguration.class)` to the six `@SpringBootTest` tests and the three live tests. Add the security import and mocks to `ChatControllerStreamTest`. Chat methods take the user ID (`stream` and `clear`), with the memory key `userId:conversationId`. Ownership checks come in phase 3. | | Existing tests must pass again before new behavior is added. |
| 2. Sign-up, sign-in, sign-out, persistence | 6 | `AuthController` (register, login, me, logout), `AuthService` (sign-up rules, `AuthenticationManager`, `SessionAuthenticationStrategy`, `signedInAt`), `AuthRequest`. `SessionAbsoluteTimeoutFilter` with `AuthProperties`. Tests: `AuthControllerTest`, `SessionCookieTest`, `SessionExpiryTest` (`MutableClock`), `AuthLogLeakTest`, `NoGeneratedPasswordTest`. | 1, 2, 3 (restore) | MVP slice, backend side. |
| 2. Sign-up, sign-in, sign-out, persistence | 7 | Frontend: `authClient.ts` (CSRF helper, register, login, logout, me, `SessionExpiredError`), `AuthProvider.tsx`, `SignInForm.tsx`, `SignUpForm.tsx`, `AccountHeader.tsx`, `App.tsx` (busy indicator, then the right screen), six error codes in `types/chat.ts` and `errorMessages.ts`. Tests for the client, the provider, and both forms. | 1, 2, 3 (restore) | MVP slice, frontend side. |
| 3. Ownership | 8 | `ConversationRegistry` owner binding (atomic), `ConversationNotFoundException`, owner checks in `ChatService`, `DELETE` returns `404` for unknown or not-owned identifiers, `ConversationExpiryTask` clears under the owner's key, `ChatController` passes the user ID. Tests: `ConversationOwnershipTest` (Constitution VI), `ChatLayerHasNoSecurityImportsTest`, and updates to `ConversationIsolationTest`, `ConversationExpiryTest`, `ClearConversationTest`. | 4 | Quickstart step 9. |
| 3. Ownership | 9 | Frontend: `chatClient.ts` sends the CSRF header on `POST` and `DELETE`, and maps `404` to `CONVERSATION_NOT_FOUND`. | 4 | |
| 4. Expired session UX | 10 | `chatClient.ts`: `401` raises `SessionExpiredError`, and a `403` refreshes once with `/me` and retries once before any bytes stream. `useChat`: `sessionExpired` state, the transcript and draft are kept. `ChatWindow`: sign-in in a native `<dialog>` over the chat. Account switch clears the transcript and restores the unsent text, which needs a `draft` prop on `Composer`. Tests: extend `useChat.session.test.tsx`; dialog and composer tests. | 3 | Quickstart step 15. |
| 4. Expired session UX | 11 | `StreamingFlushTest` extended with an authenticated user, a long stream, and a session that ends during the stream (A-14). If the stream is cut, stop and update FR-015 and the chat contract first. | 3 | Gate A-14. |
| 5. Limits | 12 | Extract `SlidingWindowLimiter`. `RateLimitFilter` keys by user ID. `AuthRateLimitFilter` (sign-in 10 per minute, sign-up 5 per hour, per address). Per-email sign-up limiter in `AuthService` (5 per hour, checked before the duplicate check). `LoginThrottle` per normalized email. Tests: `RateLimitFilterTest` update, `AuthRateLimitFilterTest`, `LoginThrottleTest`, a per-email sign-up test. | 5 | Quickstart step 11. |
| 5. Limits | 13 | Frontend: `Retry-After` shown on the sign-in and sign-up forms and in the chat (FR-030). Tests. | 5 | |
| 6. Hardening | 14 | `verify-no-secrets.mjs` extension (`frontend/src` scan for `localStorage` and `sessionStorage`), with a test. Accessibility pass (labels, autocomplete, `aria-live`, focus, dialog focus return). `.env.example` complete. | all | Quickstart steps 13 and 14. |
| 6. Hardening | 15 | `CLAUDE.md`: Docker requirement, `docker compose` commands for PostgreSQL, Flyway location, `DB_*` settings, new test classes, and no contradiction with Constitution v2.2.0. | all | Constitution follow-up. |
| 6. Hardening | 16 | Final verification: quickstart steps 4 to 16, `mvn -q -B test`, `npm test`, `npx tsc --noEmit`, `npm run build`, `npm run verify:no-secrets`. | all | Report results with the output of any failure. |

Password reset has no phase in this iteration (A-17).

## Verification performed for this refresh

- **Read**: this plan's previous version, research, data model, quickstart, both contracts, spec, PRD, constitution v2.2.0, the backend and frontend files named in the refresh request and the test directory, and the `spring-ai` and `java-springboot` skills with their security, testing, data, and configuration references.
- **Boot 4.1.1 BOM** (`spring-boot-dependencies-4.1.1.pom` in the local cache): starters present; Security 7.1.1, Flyway 12.4.0, PostgreSQL 42.7.13, Testcontainers 2.0.5, Spring Framework 7.0.9 managed. `bcprov` not managed.
- **Downloaded to a scratch directory outside the project** (`/tmp/caramel-plan-verify`), inspected with `unzip`, `javap`, and metadata reads, not built or run:
  - `spring-security-config-7.1.1`: `CsrfConfigurer.spa()` and nested `SpaCsrfTokenRequestHandler`.
  - `spring-security-crypto-7.1.1`: `Argon2PasswordEncoder.defaultsForSpringSecurity_v5_8()`, `PasswordEncoderFactories.createDelegatingPasswordEncoder()`.
  - `spring-security-web-7.1.1`: `SessionAuthenticationStrategy` with `onAuthentication`, `saveToken`, and `loadToken`.
  - `testcontainers-postgresql-2.0.5`: `org.testcontainers.postgresql.PostgreSQLContainer(DockerImageName)`. `testcontainers-2.0.5`: `DockerImageName`. `spring-boot-testcontainers-4.1.1`: `ServiceConnection`.
  - `spring-boot-docker-compose-4.1.1` metadata: `spring.docker.compose.file`, `lifecycle-management` (default `start-and-stop`), `skip.in-tests` (default `true`). Compose's JDBC connection factories are in `spring-boot-jdbc-4.1.1`.
  - Boot 4.1.1 metadata: `spring.sql.init.mode` (`spring-boot-sql`), `server.servlet.session.*` (`spring-boot-web-server`), `spring.datasource.*` (`spring-boot-jdbc`).
  - Maven Central metadata: `bcprov-jdk18on` latest release 1.87.
- **`verify-spring-ai.sh`**: it reads only Spring AI jars and `~/.m2`, and the cache holds Security 6.2.1 only, so it cannot check the Security 7.1.1 or Boot names. The checks above were made against the downloaded jars instead.
- **Not done in this refresh**: no code changed, no PRD edited, no dependencies added to the project, no tests run. Planning only.

## Decisions the user still owns

These do not block the plan, but each blocks something later:

1. **Who hosts production PostgreSQL** (needed before production deployment; recorded as open in PRD section 13 by task 1).
2. **Bot sign-up mitigation beyond the per-address and per-email limits**: email verification, CAPTCHA, or an allow-list. Constitution Principle VI requires the decision before public deployment with open registration.
3. **Duplicate-email wording** (FR-006): sign-up reveals that an address is registered, until verification exists. The spec accepts this and asks for confirmation (spec Assumptions).

Gates that are not decisions, but whose outcome can change the spec: research A-14 (a session that ends during a reply; if the stream is cut, FR-015 changes), A-9 (Compose versus `DB_*` precedence in development), and A-8 (browser acceptance of `Secure` on `localhost`).

## Complexity Tracking

No constitution violations to justify. The additions in the table above are each tied to a spec requirement or a constitution rule.

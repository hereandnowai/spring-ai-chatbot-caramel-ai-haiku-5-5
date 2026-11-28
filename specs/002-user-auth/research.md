# Research: User Authentication for the Caramel AI Tech Support Chat

**Feature**: [spec.md](spec.md) | **Plan**: [plan.md](plan.md) | **Date**: 2026-11-21 | **Refreshed**: 2026-11-28

Entries use the format Decision, Rationale, Alternatives, Evidence. Evidence labels:

- **Verified**: checked against the repository, the local Maven cache, Maven Central metadata or jars (downloaded to a scratch directory, not into the project), or the installed toolchain.
- **Unverified**: depends on a library that is not yet resolved or on a running app. Each has a gate in [quickstart.md](quickstart.md).

IDs use an `A-` prefix so they do not collide with the `R-` entries in `specs/001-tech-support-chat/research.md`.

**Refresh note (2026-11-28)**: Changed after Constitution v2.2.0 and the spec clarifications of 2026-11-28: A-2 (dependencies), A-9 (store: PostgreSQL 17, no H2), A-17 (password reset deferred), A-19 (tests). Text-only changes to remove reset references: A-6, A-11, A-16, A-18. A-11 gains the per-email sign-up limit that the spec requires. A-13 uses the existing `ApiError` record. A-5 and A-12 gained evidence or a spec link. All other decisions are unchanged.

## A-1. Session mechanism

- **Decision**: Server-side session in the servlet container, carried by an `HttpOnly` cookie. The session lives in process memory.
- **Rationale**: Constitution VI requires a cookie carrying the session credential, and sign-out must end the session on the server (FR-012). A server-side session can be invalidated at once. It needs no signing key, so there is no new signing secret to protect. Loss of sessions on restart is accepted by the PRD (section 7, Reliability) because accounts survive.
- **Alternatives**:
  - Stateless JWT in a cookie. Rejected: cannot be revoked on sign-out without a deny-list, which is server-side state anyway, and the constitution forbids JWTs for sessions.
  - Spring Session with a database. Rejected for the MVP: adds a table and a dependency to solve horizontal scale-out, which is out of scope (plan, Scale/Scope).
- **Evidence**: Constitution VI (v2.2.0) and PRD section 13 recommend this. **Verified** against the documents.

## A-2. Spring Security version and new dependencies

- **Decision**: Boot 4.1.1 manages every version below, so no version is written for them. Only `org.bouncycastle:bcprov-jdk18on` is pinned, because the Boot BOM does not manage it.
  - Main: `spring-boot-starter-security`, `spring-boot-starter-jdbc`, `spring-boot-starter-flyway`, `org.flywaydb:flyway-database-postgresql`, `org.postgresql:postgresql` (runtime), `org.bouncycastle:bcprov-jdk18on:1.87` (Argon2, see A-3), `spring-boot-docker-compose` (optional, development only).
  - Test: `spring-boot-starter-security-test`, `spring-boot-testcontainers`, `org.testcontainers:testcontainers-postgresql`, `org.testcontainers:testcontainers-junit-jupiter`.
  - Removed from the 2026-11-21 plan: `h2` (forbidden by Constitution v2.2.0), `spring-boot-starter-mail` (password reset is out of scope, A-17), and a direct `spring-security-test` entry (replaced by the starter).
- **Rationale**: In Boot 4, Flyway's auto-configuration lives in `spring-boot-starter-flyway`. Adding `flyway-core` alone does nothing. Testcontainers 2.x artifacts are managed through the Boot BOM. `bcprov` is absent from the Boot BOM, so it needs an explicit version: 1.87 is the latest release in Maven Central's metadata.
- **Evidence**:
  - **Verified** (`spring-boot-dependencies-4.1.1.pom` in the local cache): all starters above are present; `spring-security.version` 7.1.1, `flyway.version` 12.4.0, `postgresql.version` 42.7.13, `testcontainers.version` 2.0.5. `bcprov` does not appear.
  - **Verified** (`testcontainers-bom-2.0.5.pom`): `testcontainers-postgresql` and `testcontainers-junit-jupiter` are managed.
  - **Verified** (Maven Central metadata): `bcprov-jdk18on` latest release 1.87.
  - **Verified** (`spring-security-config-7.1.1.jar`, `spring-security-crypto-7.1.1.jar`, `spring-security-web-7.1.1.jar`, downloaded to a scratch directory and inspected with `javap`): the classes used in A-3, A-5 and A-6 exist.
  - The local Maven cache holds Security 6.2.1 only. `verify-spring-ai.sh` reads `~/.m2` and only Spring AI jars, so it cannot check Security 7.1.1 until the build resolves it. The checks above used the downloaded jars instead. Gate: quickstart step 4.
  - Exact Boot 4 class names such as `UserDetailsServiceAutoConfiguration` are **Unverified** until the build resolves them.

## A-3. Password hashing

- **Decision**: Argon2id through Spring Security's `Argon2PasswordEncoder.defaultsForSpringSecurity_v5_8()`, wrapped in the delegating encoder from `PasswordEncoderFactories.createDelegatingPasswordEncoder()` so a later change of algorithm needs no migration. Stored values carry the algorithm prefix (`{argon2}`).
- **Rationale**: The policy allows passwords of up to 128 characters (FR-003). bcrypt only uses the first 72 bytes, so it would silently ignore the tail of a long password, or reject it, depending on the library version. Argon2 has no such limit and is permitted by Constitution VI. The Spring defaults (16 MiB memory, 2 iterations, parallelism 1) keep one hash in the tens of milliseconds, well inside the 1-second sign-in target (SC-004), and the per-address limit (A-11) bounds how many hashes run at once.
- **Alternatives**:
  - bcrypt with a SHA-256 pre-hash to avoid the 72-byte limit. Rejected: extra custom code that a reviewer must verify, to avoid one extra dependency.
  - bcrypt without a pre-hash and a 72-byte maximum. Rejected: contradicts the 128-character maximum in the spec.
- **Evidence**: `defaultsForSpringSecurity_v5_8()` and `createDelegatingPasswordEncoder()` **Verified** in `spring-security-crypto-7.1.1.jar` (javap). The 72-byte bcrypt limit is a property of the algorithm, stated from general knowledge (**Unverified** against this repository; gate: the 128-character round-trip in quickstart step 4). Argon2 timing on the target machine is **Unverified**: measure in quickstart step 12. If one hash exceeds about 250 ms, lower the memory parameter.

## A-4. Password policy and the common-password list

- **Decision**:
  - Normalize the password with Unicode NFKC before hashing and before checking, so the same text typed on different systems gives the same hash.
  - Count length in Unicode code points, 12 to 128.
  - Check against a bundled list in `backend/src/main/resources/auth/common-passwords.txt`, loaded once into a set at startup. The list is compared case-insensitively and holds only entries of 12 characters or more, because shorter ones are already rejected by the length rule.
- **Rationale**: A bundled list has no runtime dependency, no privacy exposure, and no outage mode. Filtering to 12 or more characters keeps the file small.
- **Alternatives**: The Have I Been Pwned range API. Rejected: sends a hash prefix of every new password to a third party, and sign-up would fail whenever that service is down, which breaks the reliability goal.
- **Evidence**: The word list source is **Unverified**. The implementation must pick a list with a licence that permits redistribution (for example, a public top-passwords list) and record the source and licence in the file header.

## A-5. CSRF with a cookie session and a single-page app

- **Decision**: `http.csrf(csrf -> csrf.spa())`, the single-page-app setup of Spring Security 7.1 (token in a cookie that scripts can read, with the SPA request handler). A small filter reads the token on every response so the `XSRF-TOKEN` cookie is always set. The frontend copies the cookie value into an `X-XSRF-TOKEN` header on every `POST` and `DELETE`. A missing or invalid token returns `403`.
- **Rationale**: This is the documented Spring pattern for a separate single-page app. The CSRF cookie is not the session credential, so making it readable by scripts does not weaken A-1. The first call the app makes on load is `GET /api/auth/me`, which returns `401` for a visitor and still sets the cookie.
- **Details that matter**:
  - Spring rotates the CSRF token when a user signs in. The frontend reads the cookie before each request, never caches it, so rotation is harmless.
  - The streaming chat `POST` uses `fetch`, so it can set the header (PRD section 12, "SSE and CSRF").
  - On a `403` the client calls `GET /api/auth/me` once to get a fresh cookie and retries the request once, before any bytes are streamed.
  - The CSRF check runs before authorization. An unauthenticated `POST` without a token gets `403 CSRF_INVALID`, not `401`. The refresh in the previous bullet then turns a visitor's retry into a `401`.
- **Alternatives**: Disable CSRF and rely on `SameSite=Lax`. Rejected: Constitution VI requires a CSRF token on state-changing calls.
- **Evidence**: **Verified**: `CsrfConfigurer.spa()` and its nested `SpaCsrfTokenRequestHandler` exist in `spring-security-config-7.1.1.jar` (javap of the downloaded jar). The behavior is gated by the CSRF tests in quickstart step 7.

## A-6. Auth endpoints and the security filter chain

- **Decision**: A JSON `AuthController` handles register, login, and `me`. Login calls a standard `AuthenticationManager` built on `DaoAuthenticationProvider`, a JDBC-backed `UserDetailsService`, and the `PasswordEncoder` from A-3. On success (register and login) the controller saves the `SecurityContext` to the session explicitly and calls Spring's `SessionAuthenticationStrategy`, which changes the session ID and rotates the CSRF token. Logout uses the filter chain's logout support (`POST /api/auth/logout`, response `204` whether or not a session exists, so the call is idempotent). Authorization rules: `register` and `login` are public. Everything else requires authentication.
- **Rationale**: `DaoAuthenticationProvider` already hides "user not found" behind the same `BadCredentialsException` as a wrong password, and runs a dummy hash for an unknown user so the response time does not reveal registration (FR-008). Spring Security 6 and later no longer saves the context to the session automatically for custom login code, so the explicit save is required. Changing the session ID on login prevents session fixation.
- **Alternatives**: Spring's built-in form login. Rejected: it redirects on success and failure, which does not suit a JSON API.
- **Evidence**: `SessionAuthenticationStrategy` (with `onAuthentication`, `saveToken`, `loadToken`) **Verified** in `spring-security-web-7.1.1.jar`. Behavior is gated by the login tests and quickstart steps 6 and 7.

## A-7. Session lifetime

- **Decision**:
  - Idle limit: `server.servlet.session.timeout=8h` (property verified in `spring-boot-web-server` 4.1.1).
  - Absolute limit: a filter reads a `signedInAt` session attribute, set at sign-in from the injected `Clock`, and invalidates the session when it is older than 7 days.
  - Both values are configuration properties.
- **Rationale**: The container tracks idle time. It does not track total age from sign-in, so the absolute limit needs a small filter. Using the injected `Clock` lets tests advance time with the existing `MutableClock`.
- **Evidence**: `MutableClock` exists in `backend/src/test/java/ai/caramel/support/` (**Verified**).

## A-8. Cookie attributes and local development

- **Decision**: `server.servlet.session.cookie.http-only=true`, `same-site=lax`, and `secure=${SESSION_COOKIE_SECURE:true}`. `.env.example` documents `SESSION_COOKIE_SECURE=false` for local HTTP development when a browser rejects secure cookies on plain HTTP.
- **Rationale**: Constitution VI allows relaxing `Secure` for local development by configuration only. Defaulting to `true` makes the unsafe state opt-in. Chrome and Firefox treat `http://localhost` as a trustworthy origin and accept secure cookies there, so the default should work for the browser flow.
- **Evidence**: The three property names are **Verified** in `spring-boot-web-server` 4.1.1. Browser behavior for `localhost` is **Unverified** here. Gate: quickstart step 6. Safari is known to differ, so the documented override covers it.

## A-9. User store

- **Decision**:
  - PostgreSQL 17 in every environment, image `pgvector/pgvector:pg17`, as Constitution v2.2.0 requires. No H2 and no other embedded database.
  - Access through Spring's `JdbcClient`. No JPA and no Hibernate.
  - The schema changes only through Flyway migrations in `backend/src/main/resources/db/migration` (`V1__create_users.sql`, then `V2__...`). `spring.sql.init.mode=never` turns off library schema initialization.
  - Development: `compose.yaml` at the repository root with one service, `postgres`: image `pgvector/pgvector:pg17`, port bound to `127.0.0.1:5432`, a named volume, a `pg_isready` healthcheck, and environment `POSTGRES_DB=caramel`, `POSTGRES_USER` and `POSTGRES_PASSWORD` read from `.env`. The backend, which runs from `backend/`, sets `spring.docker.compose.file=../compose.yaml` and `spring.docker.compose.lifecycle-management=start-only`.
  - Connection settings come from `.env`: `spring.datasource.url=${DB_URL:jdbc:postgresql://localhost:5432/caramel}`, `spring.datasource.username=${DB_USERNAME:caramel}`, `spring.datasource.password=${DB_PASSWORD:}`.
  - `V1__create_users.sql` creates the `users` table from data-model.md: `id uuid primary key` (generated by the server), `email varchar(254) not null`, a unique index on `lower(email)`, `password_hash text not null`, and `created_at timestamptz not null default now()`.
- **Rationale**: Constitution v2.2.0 requires PostgreSQL 17 everywhere, a Flyway-only schema, and connection settings from `.env`. Two tables do not need an object-relational mapper, so `JdbcClient` keeps the code small. Testing against the same image as development removes a class of H2-versus-PostgreSQL surprises.
- **Alternatives**:
  - H2 in development and tests (the 2026-11-21 decision). Rejected: forbidden by Constitution v2.2.0.
  - `schema.sql` with `CREATE TABLE IF NOT EXISTS`. Rejected: the constitution allows schema changes only through Flyway.
  - Spring Data JPA. Rejected: not needed for two tables, and it adds Hibernate DDL, which the constitution turns off.
- **Compose and the `DB_*` settings**: With Compose running, Boot's Compose support can supply the datasource details itself. **Unverified** whether those details then override `DB_*`. Gate: quickstart step 3 checks which credentials the backend uses.
- **Evidence**:
  - **Verified** (Boot 4.1.1 BOM): `spring-boot-starter-flyway`, `flyway-database-postgresql` and `postgresql` are managed. In Boot 4 the Flyway auto-configuration lives in the starter.
  - **Verified** (`spring-boot-docker-compose-4.1.1.jar` metadata): `spring.docker.compose.file` (empty default, so `compose.yaml` is searched in the working directory), `lifecycle-management` (default `start-and-stop`), and `skip.in-tests` (default `true`, so `@SpringBootTest` does not start Compose).
  - **Verified** (`spring-boot-sql-4.1.1.jar` and `spring-boot-jdbc-4.1.1.jar` metadata): `spring.sql.init.mode`, `spring.datasource.url`, `username` and `password`.
  - **Verified** (`testcontainers-postgresql-2.0.5.jar`): `org.testcontainers.postgresql.PostgreSQLContainer` has a constructor that takes a `DockerImageName`.
  - **Unverified**: Flyway applies `V1` on PostgreSQL 17 here; that the `pgvector/pgvector:pg17` image has `pg_isready` (it is built on the official `postgres` image, which includes it). Gate: quickstart steps 2 and 3.

## A-10. Conversation ownership and memory scoping

- **Decision**:
  - `ConversationRegistry` stores the owner's user ID with each conversation. The first accepted request for an identifier binds it to that user.
  - Any request by a different user for a bound identifier raises `ConversationNotFoundException`, mapped to `404`.
  - The chat service receives the user ID as a plain argument. Chat memory is stored under the key `userId:conversationId`.
  - The binding is created atomically, so two users racing for a new identifier cannot both own it.
  - `DELETE` for an unknown identifier now returns `404`, like a not-owned one, so a probing user cannot tell the two apart.
  - The binding is released when the owner clears the conversation, when the idle expiry removes it, or on restart. Sign-out does not release it.
- **Rationale**: The 404 rule (Constitution VI) and "separate histories for the same identifier" (spec FR-018 as first drafted) conflict: if a second user is refused, they never get a history. The binding gives the 404. The composite memory key is defense in depth, so even a registry bug cannot let two users share a history. The spec wording for FR-018 and User Story 4 was corrected to match (see the spec Clarifications, 2026-11-21 entry).
- **Residual risk**: A user who probes with an unused identifier binds it. Probing therefore reveals whether an identifier is in use, but only for identifiers that are guessable. The web client generates random v4 UUIDs with `crypto.randomUUID()` (122 bits of entropy), so guessing a real user's identifier is not feasible. The backend validation (`ChatRequest`) enforces only the canonical UUID format, not randomness, so a caller who picks a predictable identifier can have it probed. This is the caller's own choice and is accepted.
- **Alternatives**: Memory keyed by identifier alone. Rejected: removes defense in depth. A registry in a database. Rejected: Constitution V forbids persisting ownership bindings.
- **Evidence**: Existing `ConversationRegistry` is keyed by `conversationId` with `tryBeginTurn` using `computeIfAbsent` (**Verified** in `backend/src/main/java/ai/caramel/support/chat/ConversationRegistry.java`, as it is after feature 003).

## A-11. Rate limits

- **Decision**:
  - Extract the existing sliding-window logic from `RateLimitFilter` into a reusable `SlidingWindowLimiter`.
  - Chat: the filter keys on the authenticated user ID instead of the client address. Default stays at 20 per minute.
  - Sign-in: `AuthRateLimitFilter` limits `POST /api/auth/login` per client address, 10 per minute. Sign-up: the same filter limits `POST /api/auth/register` per client address, 5 per hour.
  - Sign-up per email: `AuthService` limits sign-up attempts per normalized email address, 5 per hour. The check runs before the duplicate check, so the response does not reveal whether the address is registered. This limit is required by the spec (Assumptions, default rate limits, and the 2026-11-28 clarification); the 2026-11-21 plan missed it.
  - Per-account throttling for sign-in is separate (A-12).
- **Rationale**: The existing filter already implements the contract (429 with `Retry-After` and a body). Reusing it avoids a second implementation. Security's filter runs before ordinary servlet filters, so the user is already authenticated when the chat limiter runs. No new dependency is needed. `bucket4j` is in the local cache, but its token-bucket behavior differs from the sliding window already shipped and tested.
- **Trade-off**: A per-address sign-up limit penalizes users behind a shared network. Sign-ups are rare, and this is the constitution's baseline against bot sign-ups (Principle VI). Email verification or CAPTCHA remains an open decision before public deployment (plan, Constitution Check).
- **Evidence**: Existing filter reviewed (**Verified**). Filter ordering relative to Spring Security is **Unverified** until the dependency resolves. Gate: the `RateLimitFilterTest` update and the limit checks in quickstart step 11.

## A-12. Brute-force protection per account

- **Decision**: A `LoginThrottle` in process memory tracks failed sign-ins per normalized email address, whether or not the address is registered. After 5 failures in 15 minutes, further attempts are refused with `429` and a `Retry-After`. The wait starts at 30 seconds and doubles with each further failure, capped at 15 minutes. A success clears the count.
- **Rationale**: Tracking unregistered addresses the same way as registered ones keeps the response identical, so the throttle does not leak registration (FR-008). A capped, increasing delay, not a permanent lockout, limits what an attacker gains by deliberately locking a victim out.
- **Known weakness**: An attacker can still keep a chosen account in a delay of up to 15 minutes by sending bad attempts. This is accepted for the MVP. The spec Assumptions (updated 2026-11-28) now record this residual weakness. Mitigations for later: per-address plus per-account tracking, MFA, or CAPTCHA.
- **Evidence**: Thresholds come from the spec Assumptions. State is lost on restart (accepted).

## A-13. Error responses and the existing exception handler

- **Decision**:
  - Auth errors use the existing `ApiError` record (`web/ApiError.java`), so every error body has one shape: `{ code, message, retryAfterSeconds }`. `ApiError` gains one optional component, `field` (`email` or `password`), serialized only when set, so chat bodies do not change. FR-030 needs it to show each validation message next to its field.
  - `ChatErrorCode`, the shared API and UI error enum, gains `UNAUTHENTICATED`, `CSRF_INVALID`, `CONVERSATION_NOT_FOUND`, `INVALID_CREDENTIALS`, `EMAIL_UNAVAILABLE`, and `WEAK_PASSWORD`. `INVALID_REQUEST` and `RATE_LIMITED` already exist. Auth messages come from the backend, so `INVALID_REQUEST` can carry auth text on the sign-up form instead of the chat composer text.
  - A JSON authentication entry point returns `401` with code `UNAUTHENTICATED` and no `WWW-Authenticate` header, so a browser never shows a native login dialog or an HTML login page.
  - A JSON access-denied handler returns `403` with code `CSRF_INVALID`. The only authorization rules in this feature are "public" and "authenticated", so a `403` comes only from the CSRF check.
  - `ConversationNotFoundException` maps to `404 CONVERSATION_NOT_FOUND`.
  - Status mapping: `INVALID_REQUEST` 400, `WEAK_PASSWORD` 400, `INVALID_CREDENTIALS` 401, `UNAUTHENTICATED` 401, `CSRF_INVALID` 403, `CONVERSATION_NOT_FOUND` 404, `EMAIL_UNAVAILABLE` 409, `RATE_LIMITED` 429.
  - `GlobalExceptionHandler` gets a rule to re-throw `AccessDeniedException` and `AuthenticationException`.
- **Rationale**: `GlobalExceptionHandler` has a catch-all `@ExceptionHandler(Exception.class)` that returns `500`. If any security exception ever reaches it, a `401` or `403` would turn into a `500`. Re-throwing prevents that. One error shape keeps the frontend's error handling to one parser.
- **Evidence**: Catch-all handler **Verified** in `backend/src/main/java/ai/caramel/support/web/GlobalExceptionHandler.java`. Serialization of an optional `field` component (`@JsonInclude(NON_NULL)` on that component, with Jackson 3 annotations in `com.fasterxml.jackson.annotation`) is **Unverified** until the chat JSON test confirms bodies are unchanged.

## A-14. Authentication with streamed responses

- **Decision**: The controller reads the user ID from the request thread before the stream starts. The reactive pipeline never touches the security context. A test confirms that a long streamed reply completes while the session stays valid, and that signing out in another request does not corrupt a reply already in progress.
- **Rationale**: Security 6 and later also authorizes asynchronous dispatches. The streaming reply is dispatched asynchronously, so the session must still be readable when the stream completes. Capturing the ID early removes any dependence on thread-bound context.
- **Evidence**: **Unverified**. `StreamingFlushTest` already exercises streaming. Gate: extend it with an authenticated user, and check that the first event is flushed before the stream ends.
- **Result of the gate (T105, 2026-11-28): FAILED. The reply stream is cut when the session ends mid-reply.** The test `StreamingFlushTest.signingOutMidReplyDoesNotCutTheStreamAndTheNextCallIsRefused` signs in, starts an 8-token reply, and signs out over a second connection at the first token. The client then fails with `Premature EOF` before the last token and before `done`. The server logs `AuthorizationDeniedException: Access Denied` from `AuthorizationFilter`, raised in the dispatcher servlet after the response was already committed. The stack does not name the dispatch type. The likely cause is that Security re-authorizes a later dispatch of the same request (for example the async completion of the reply), and the session is gone by then. This is a hypothesis, not yet confirmed. The first-token and sign-in path is not affected.
  - The **Decision** above does not hold as written. FR-015 and `contracts/chat-api-auth-changes.md` (SSE section) must be decided before more code. Options: (a) let a reply that is already streaming finish, by skipping authorization for that dispatch, which needs a change to the filter chain and a new test; (b) keep the cut, and have the UI show "Your reply was interrupted. Sign in again to continue", which changes FR-015 and the contract to match.
  - No production code was changed for this result. The failing test is kept as the evidence, and it is not weakened or skipped.
  - Re-run in the Phase 5 session (`cd backend && mvn -B test -Dtest=StreamingFlushTest`): the same failure, `IO Premature EOF` at `streamAndSignOutAtFirstToken`. Still FAILED. T105 stays unchecked until FR-015 and this decision are settled.
  - Frontend work for Phase 5 (T106 to T117) does not depend on this result. The expired-session dialog covers a `401` on a new request, not a stream cut by sign-out. The "interrupted" wording of option (b) would be a later UI change.

## A-15. Default generated user

- **Decision**: Define our own `UserDetailsService` bean so Spring Boot's default in-memory user is not created. Add a test that fails if the log output contains "Using generated security password".
- **Rationale**: Without a custom user service, Boot creates a user with a random password and prints it to the log at startup. That would put a credential in the log (Constitution II).
- **Evidence**: **Unverified** for Boot 4 until the dependency resolves. The log assertion is the safety net.

## A-16. Logging and the secret scan

- **Decision**:
  - Keep Spring Security logging at the default level, and set `logging.level.org.springframework.security=WARN` explicitly.
  - Log one line per security event (sign-up, sign-in failure, throttle) with the user ID or, where needed, the email address. Never log passwords, session IDs, CSRF tokens, or reset tokens.
  - A test captures log output while it signs up, signs in, and fails a sign-in, and fails if the password or session ID appears.
  - Extend `frontend/scripts/verify-no-secrets.mjs` so it also fails if the frontend source uses `localStorage` or `sessionStorage` (Constitution VI). It scans `src/`, because library code in `dist/` may mention these names for unrelated reasons.
- **Evidence**: Existing script reviewed (**Verified**). It currently scans only `dist/` for the provider key.

## A-17. Password reset (deferred, out of scope for this iteration)

- **Decision**: Password reset is out of scope for this iteration. Spec User Story 6 and FR-025 to FR-027 sit under "Out of scope (future)", and Constitution Principle I lists "Password reset by email (future)". No reset endpoints, tables, mailer, or session registry are built. The contract and the plan have no reset paths.
- **Future note**: When reset is delivered, start only after an email provider is chosen. Keep the design from the 2026-11-21 plan: a random 32-byte token stored only as its SHA-256 hash, single use, expiry 60 minutes, the token in the URL fragment so it never reaches a server log or a `Referer` header, a mailer behind an interface, and every other session of the user ended on a successful reset (this needs a session registry). Constitution VI requires reset tokens to be single use and time-limited.
- **Evidence**: Spec Clarifications, 2026-11-28 entry, and Constitution v2.2.0 (Principle I and VI).

## A-18. Frontend structure

- **Decision**:
  - No router library. A small auth state (`loading`, `signedOut`, `signedIn`) chooses between the sign-in form, the sign-up form, and the chat.
  - One shared CSRF helper in `authClient.ts` reads the `XSRF-TOKEN` cookie and sends `X-XSRF-TOKEN` on `POST` and `DELETE`. `chatClient.ts` and `authClient.ts` both use it. A `401` from a chat call raises `SessionExpiredError`. A `401` from `POST /api/auth/login` is a wrong password, not an expired session, and the form shows its message instead.
  - On a `401` while chatting, the chat stays mounted and a sign-in dialog (a native `<dialog>` element, which traps focus and returns it on close) opens on top. The transcript and the failed reply stay visible. After a successful sign-in the user retries with the existing retry action.
  - If the user signs in again as a different account, the transcript is cleared, a new conversation identifier is created, and the unsent text is put back in the message box. This prevents one user's conversation from being shown to the next user on a shared computer.
  - Explicit sign-out clears all chat state.
- **Rationale**: Keeping the chat mounted is the simplest way to satisfy FR-015 (keep the draft). A router would add a dependency for three screens.
- **Accessibility**: Labeled inputs, `autocomplete` values (`email`, `new-password`, `current-password`), errors in an `aria-live` region, focus moved to the first invalid field, and the dialog traps focus and returns it on close (FR-029).
- **Evidence**: Existing hook and client reviewed (**Verified**): `useChat` holds the transcript and conversation identifier, and `retry` already resends the question above a failed reply. `Composer` clears its text on submit, so the failed message stays only in the transcript. The draft rule therefore depends on the transcript, which is what the design uses.

## A-19. Testing strategy and effect on existing tests

- **Decision**:
  - One shared Testcontainers configuration, `backend/src/test/java/ai/caramel/support/TestcontainersConfiguration.java`: `@TestConfiguration(proxyBeanMethods = false)` with a `@Bean @ServiceConnection` that returns a `PostgreSQLContainer` (`org.testcontainers.postgresql`, Testcontainers 2.x) built from `DockerImageName.parse("pgvector/pgvector:pg17").asCompatibleSubstituteFor("postgres")`.
  - The container is a static singleton, started once per test run. Every Spring context in the run gets the same container instead of a new one, and Testcontainers' Ryuk container removes it when the run ends.
  - Every `@SpringBootTest` imports the configuration explicitly (`@Import(TestcontainersConfiguration.class)`).
  - Tests use random email addresses, because all contexts share one database and no test may assume an empty `users` table.
  - A test helper `AuthTestSupport` signs a request in as a given user (a security request post-processor with an `AuthenticatedUser` principal) and adds the CSRF token. Tests of security behavior (401, 403, cookie flags) use the real sign-in and CSRF flow instead of the helper.
- **Existing tests affected** (**Verified** by reading them):
  - Full-context tests that need the Testcontainers import: `ConversationIsolationTest`, `MemoryWindowTest`, `ApiKeyLeakTest`, `StreamingFlushTest`, `ClearConversationTest`, `ConversationBusyTest`. The live tests `ProviderSmokeIT`, `ThinkingSmokeIT`, and `GuardrailEvalIT` are also `@SpringBootTest` and also need the import, and therefore Docker.
  - Slice test `web/ChatControllerStreamTest` (`@WebMvcTest(ChatController.class)`): no database. It imports `SecurityConfig`, mocks `UserDetailsService`, and gets the `Clock` and `SupportProperties` beans the filters need. Its requests are authenticated with CSRF.
  - Unit tests that call `ChatService.stream` or `clear` directly need the user ID argument: `chat/ChatServiceStreamTest`, `chat/ChatServiceFailureTest`, `chat/ChatServiceThinkingTest`, `chat/ConversationExpiryTest` (which also checks that the owner's memory key is cleared).
  - `web/RateLimitFilterTest`: the limit is keyed by user ID now, not by client address.
  - Live tests that call the service directly (`live/ThinkingSmokeIT`, `live/GuardrailEvalIT`) need the user ID argument as well.
- **Required new tests** (Constitution VI and Principle V): `ChatEndpointsAuthTest` (401 on both chat endpoints), `ConversationOwnershipTest` (404 for another user's continue and delete), `UserRepositoryTest` (password stored as a hash only), `SessionCookieTest` (`HttpOnly`, `SameSite=Lax`, `Secure` unless relaxed), and `ChatLayerHasNoSecurityImportsTest`.
- **Additional tests**: CSRF (`403` without a token, `ChatEndpointsAuthTest` or `CsrfTest`), generic sign-in error and equal timing class, throttle backoff, per-email sign-up limit, absolute and idle expiry using `MutableClock`, no password or session ID in logs (`AuthLogLeakTest`), no generated-password log line, per-user versus per-address limits, and `StreamingFlushTest` with an authenticated user and a session that ends during the stream (A-14).
- **Evidence**: The Testcontainers package and `DockerImageName` are **Verified** in the 2.0.5 jars. The Testcontainers 2.0.5 version is managed by the Boot 4.1.1 BOM. The test list is **Verified** against the test directory on 2026-11-28.

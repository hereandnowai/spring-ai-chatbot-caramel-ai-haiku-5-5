# Quickstart: Validating User Authentication

**Plan**: [plan.md](plan.md) | **Contracts**: [contracts/](contracts/) | **Data model**: [data-model.md](data-model.md)

This is a validation guide. It describes how to prove the feature works end to end once it is built, and it contains no implementation code. The new files and settings named below do not exist yet. Commands for the existing app are the ones in `CLAUDE.md`.

Steps marked **Gate** resolve an item that research marked **Unverified**. Run them early.

## Prerequisites

- Docker running (Docker Desktop, or a Docker Engine). Two things need it: `docker compose` runs the local PostgreSQL 17, and the backend tests start PostgreSQL 17 through Testcontainers. Constitution v2.2.0 requires this.
- Java 21, Maven 3.9, Node 22 (installed here: OpenJDK 21.0.13, Maven 3.9.12, Node 22.22.2).
- Network access on the first build, so Maven can resolve Spring Security 7.1.1, PostgreSQL 42.7.13, Flyway 12.4.0, and Testcontainers 2.0.5 (research A-2).
- A Google AI Studio key in `.env`, for steps that send a real chat message. Steps that only touch sign-up, sign-in, ownership, and limits use a stubbed model in automated tests and do not need it. The backend still refuses to start without a key, as in 001.
- Ports 5432 (PostgreSQL), 8082 (backend), and 5173 (frontend) free. If one is busy, wait and retry for up to 10 minutes. Do not stop anything you did not start.
- `curl` and `jq` for the HTTP checks.

## 1. Configure `.env`

Put these lines in `.env` (the git-ignored file at the repository root). `.env.example` holds a placeholder for each:

- `GOOGLE_API_KEY`: as in 001.
- `POSTGRES_DB=caramel`, `POSTGRES_USER`, `POSTGRES_PASSWORD`: read by `compose.yaml` to create the local database.
- `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`: read by the backend. Use the same user and password as `POSTGRES_*` for local development.
- `SESSION_COOKIE_SECURE`: `true` by default. Set to `false` only for local HTTP when your browser or `curl` refuses a secure cookie.

**Expected**: `.env` is still git-ignored. `.env.example` has a placeholder for every secret and no real value.

## 2. Start PostgreSQL 17

```bash
docker compose up -d
docker compose ps
```

**Expected**: the `postgres` service is `healthy`, uses the image `pgvector/pgvector:pg17`, and listens on `127.0.0.1:5432`. The data is in a named volume, so it survives `docker compose down`.

## 3. Gate: database, migration, and which credentials are used

```bash
docker compose exec postgres sh -c 'psql -U "$POSTGRES_USER" -d "$POSTGRES_DB" -c "\d users"'
docker compose exec postgres sh -c 'psql -U "$POSTGRES_USER" -d "$POSTGRES_DB" -c "select version, description from flyway_schema_history;"'
```

**Expected**: the `users` table exists with a unique index on `lower(email)`, and the history has `V1` (`create users`). Migrations run when the backend starts (step 5), so run this check after that start.

Then check the precedence question in research A-9: with Compose running, set `DB_PASSWORD` to a wrong value in `.env`, start the backend, and see whether it connects. If it connects, Compose's connection details override `DB_*` in development. Restore the value and record the result in `research.md` A-9.

## 4. Build and run the automated tests

```bash
cd backend && mvn -q -B -DskipTests package
cd backend && mvn -B test -Dtest=PasswordEncoderTest
cd backend && mvn -q -B test
cd frontend && npm test && npx tsc --noEmit && npm run build && npm run verify:no-secrets
```

**Expected**: the build resolves the new dependencies. `PasswordEncoderTest` shows that a 128-character password round-trips and that a password differing only in its last character is rejected (research A-3). If it fails, record why in `research.md` before continuing. The full backend suite passes with Docker running. Live provider tests are skipped without a key, as before.

Tests that Constitution VI requires before merge, each runnable alone with `mvn -B test -Dtest=<Class>`:

| Requirement | Test class |
|-------------|-----------|
| `401` for unauthenticated calls to both chat endpoints | `ChatEndpointsAuthTest` |
| `404` for another user's continue and delete, and for another user's `DELETE` of an unknown id | `ConversationOwnershipTest` |
| Password stored as a hash only | `UserRepositoryTest` |
| Session cookie is `HttpOnly` (with `SameSite=Lax`) | `SessionCookieTest` |

## 5. Start the backend and the frontend

Terminal 1:

```bash
cd backend && mvn spring-boot:run 2>&1 | tee backend.log
```

Terminal 2:

```bash
cd frontend && npm run dev
```

**Expected**: backend on port 8082 and frontend on port 5173. The backend log does not contain "Using generated security password" (research A-15):

```bash
grep -i "generated security password" backend.log || echo "none (good)"
```

`backend.log` is git-ignored (`*.log`). It is used by the scans in steps 13 and 16.

## 6. Gate: session cookie and CSRF cookie

```bash
curl -si -c /tmp/caramel-a.jar http://localhost:8082/api/auth/me
```

**Expected**: status `401`, body code `UNAUTHENTICATED`, no `WWW-Authenticate` header, and a `Set-Cookie: XSRF-TOKEN=...` header. This proves a visitor gets a CSRF token (research A-5).

Register a user. Read the token from the jar first, then send it back:

```bash
TOKEN=$(awk '$6=="XSRF-TOKEN"{print $7}' /tmp/caramel-a.jar)
curl -si -b /tmp/caramel-a.jar -c /tmp/caramel-a.jar -H "X-XSRF-TOKEN: $TOKEN" -H 'Content-Type: application/json' \
  -d '{"email":"Ana@Example.com","password":"correct-horse-battery-staple-42"}' \
  http://localhost:8082/api/auth/register
```

**Expected**: `201`, body `{ "id": "...", "email": "ana@example.com" }` (lower case), and a `Set-Cookie` for the session containing `HttpOnly`, `SameSite=Lax`, and, unless you relaxed it, `Secure`. If `curl` does not send a secure cookie over HTTP, set `SESSION_COOKIE_SECURE=false` and restart. Record whether Chrome and Firefox accepted the secure cookie on `http://localhost` (research A-8).

## 7. CSRF and protected endpoints (User Story 4, FR-014, FR-016)

Using the jar from step 6, and a new conversation identifier `CID=$(uuidgen)`:

| Check | Command outline | Expected |
|-------|-----------------|----------|
| No session | `POST /api/chat` with a fresh jar and a valid token | `401 UNAUTHENTICATED` |
| No CSRF header | `POST /api/chat` with the session jar, no `X-XSRF-TOKEN` | `403 CSRF_INVALID` |
| Valid | `POST /api/chat` with session and header, body `{conversationId, message}` | `200`, `text/event-stream` |
| Delete, no session | `DELETE /api/chat/$CID` with a fresh jar and a valid token | `401` |
| Sign-in wrong password | `POST /api/auth/login` with a wrong password | `401 INVALID_CREDENTIALS`, message "Email or password is incorrect" |
| Sign-in unknown email | `POST /api/auth/login` with an unregistered email | Same status, code, and message as the row above |

After a sign-in the token changes. Re-read the jar before the next call (research A-5). The sign-in failure rows are not session expiries: the chat client must not treat them as one.

## 8. Primary flow in the browser (SC-003, User Stories 1 to 3)

1. Open `http://localhost:5173/`. **Expected**: the sign-in screen, no chat (FR-031). While the session is being restored, a busy indicator and no form (FR-034).
2. Choose "Sign up", enter a valid email and a password of 12 or more characters. **Expected**: the chat opens without a page reload (FR-009), and the header shows the email and "Sign out" (FR-033).
3. Send "How do I handle a 429 error?". **Expected**: the reply starts within 2 seconds (SC-005).
4. Reload the page. **Expected**: still signed in, a new empty chat (FR-010). The conversation resets on reload, as in 001.
5. In the browser developer tools, open the cookies and the storage. **Expected**: the session cookie is marked `HttpOnly`. Local storage and session storage hold nothing from this app.
6. Choose "Sign out". **Expected**: the sign-in screen replaces the chat. Press the browser Back button. **Expected**: no chat content (User Story 2, scenario 5).
7. Sign up with the same email again. **Expected**: a neutral message with code `EMAIL_UNAVAILABLE` that does not confirm the address is registered and points to sign-in or to contacting support (FR-006). No second account. The sign-in screen has no reset link: the text reads "Contact support to reset your password" (User Story 2, scenario 7).

Time steps 2 to 3 with a stopwatch. **Expected**: under 3 minutes in total.

## 9. Ownership between two users (User Story 4, SC-001, SC-002; Constitution VI test 2)

Use two jars, `/tmp/caramel-a.jar` and `/tmp/caramel-b.jar`, one signed-in user each, and a shared `CID`.

| Step | Expected |
|------|----------|
| User A `POST /api/chat` with `CID` | `200` |
| User B `POST /api/chat` with the same `CID` | `404 CONVERSATION_NOT_FOUND`, and the model is not called |
| User B `DELETE /api/chat/$CID` | `404`, and A's conversation is intact |
| User A sends a follow-up on `CID` that refers to the first message | The reply uses the earlier context |
| User A `DELETE /api/chat/$CID` | `204` |
| User B `POST /api/chat` with `CID` | `200`, and the reply has no context from A |
| User B `DELETE /api/chat/<unused uuid>` | `404`, the same response as the not-owned case |

## 10. Passwords stored as hashes, and the cookie flag (Constitution VI tests 3 and 4)

- **Hash only**:

  ```bash
  docker compose exec postgres sh -c 'psql -U "$POSTGRES_USER" -d "$POSTGRES_DB" -c "select email, left(password_hash, 8) as prefix from users;"'
  ```

  **Expected**: the `password_hash` starts with `{argon2}`, and the password does not appear anywhere in the row. The automated `UserRepositoryTest` checks the same thing.
- **Cookie flag**: the `Set-Cookie` line in step 6 includes `HttpOnly`. The automated `SessionCookieTest` checks the same thing.

## 11. Limits and throttle (User Story 5, SC-008, SC-009)

1. Per-user limit: as user A, send 21 messages within a minute. **Expected**: the 21st gets `429` with `Retry-After`.
2. Shared network: from the same address, as user B, send a message right after. **Expected**: it succeeds, because the chat limit is per user, not per address.
3. Throttle: send 6 wrong passwords for one email within a minute, then the correct password. **Expected**: from the sixth attempt on, `429` with `Retry-After`, and the correct password is also refused until the delay passes. The wait grows with each further failure and never exceeds 15 minutes.
4. Same check with an unregistered email. **Expected**: the same responses, so the throttle does not reveal registration.
5. Address limits: send 6 sign-up requests within an hour from one address, each with a different email. **Expected**: the sixth gets `429`. Sign-in: 11 attempts in a minute from one address get `429` on the eleventh.
6. Email limit: send 6 sign-up requests for the same email within an hour, from different addresses if you can. **Expected**: the sixth gets `429`, and the response does not depend on whether the address is registered.

## 12. Gate: latency (SC-004, SC-005)

- Time a sign-in: `curl -s -o /dev/null -w '%{time_total}\n' ... /api/auth/login`. **Expected**: under 1 second, including hashing.
- Time one password hash through the encoder test output or a log line at `DEBUG` in the test only. **Expected**: about 250 ms or less. If it is slower, lower the Argon2 memory setting and record the value in `research.md` A-3.
- Send 10 chat messages as a signed-in user and note the time to the first token. **Expected**: at least 9 of 10 under 2 seconds, the same target as 001.

## 13. Logs and secret scan (SC-006; Constitution II)

```bash
cd frontend && npm run build && npm run verify:no-secrets
```

**Expected**: passes. The script fails if `frontend/src` uses `localStorage` or `sessionStorage` (research A-16), or if the built bundle contains the provider key.

Then grep the backend log from steps 5 to 15:

```bash
SESSION_ID=$(awk '$6=="JSESSIONID"{print $7}' /tmp/caramel-a.jar)
CSRF_VALUE=$(awk '$6=="XSRF-TOKEN"{print $7}' /tmp/caramel-a.jar)
test -n "$SESSION_ID" && test -n "$CSRF_VALUE" || { echo "read the jar first (step 6 and step 7)"; exit 1; }
grep -F -e 'correct-horse-battery-staple-42' -e "$SESSION_ID" -e "$CSRF_VALUE" backend.log || echo "none (good)"
```

The guard matters: an empty value would be an empty pattern, which matches every line. The check fails loudly instead.

**Expected**: no password, no session identifier, and no CSRF token in the log. The automated `AuthLogLeakTest` checks the same thing.

## 14. Accessibility (SC-010, FR-029, FR-030)

Using only the keyboard, complete sign-up, sign-in, and sign-out. With a screen reader on, submit the sign-in form with a wrong password.

**Expected**: every field is reachable by Tab and has a label, the error is announced without moving focus away from the form, and a password manager offers to fill and save the credentials (the `autocomplete` values are `email`, `current-password`, and `new-password`). A validation error appears next to its field, and the first invalid field receives focus.

## 15. Expired session keeps the draft; a session that ends mid-reply (User Story 3, FR-015, FR-032)

Set `server.servlet.session.timeout` to a short value for this run (for example `1m`, a property verified in Boot 4.1.1), sign in, send one message, wait for the timeout, then type and send a second message.

**Expected**: a dialog says the session expired and offers sign-in, the chat and the failed message stay visible, and after signing in again as the same user the Retry action sends the message. Repeat, signing in as a different user. **Expected**: the old transcript is gone, a new conversation starts, and the unsent text is back in the message box.

Mid-reply case (research A-14): start a long reply, and end the session in another request before the reply finishes. **Expected**: the reply finishes. The next request returns `401`. If the reply is cut instead, stop and record the result in `research.md` A-14 and in the spec FR-015 clarification before changing any code.

The 7-day absolute limit is checked by `SessionExpiryTest` with the mutable test clock, not by waiting.

## 16. Restart keeps accounts, not sessions (FR-020)

Stop the backend (`Ctrl+C`). Leave PostgreSQL running. Start the backend again.

**Expected**: the old session is gone, so the browser returns to the sign-in screen. The same email and password sign in again, because the account is in PostgreSQL (FR-020). Chat memory and conversation ownership are empty after the restart, as the spec accepts.

Then stop PostgreSQL with `docker compose stop postgres` (not `down -v`, which deletes the data) if you are finished.

# Chat API Changes for Authentication

**Base contract**: [`specs/001-tech-support-chat/contracts/chat-api.openapi.yaml`](../../001-tech-support-chat/contracts/chat-api.openapi.yaml) and [`sse-events.md`](../../001-tech-support-chat/contracts/sse-events.md)

**Auth contract**: [auth-api.openapi.yaml](auth-api.openapi.yaml)

This file lists only what changes in the 001 chat contract. Anything not mentioned here is unchanged: the request body, the SSE events, the 4,000-character limit, the busy rule, and the provider error codes.

Constitution V requires that any contract change updates the PRD first. The first implementation task (plan, Implementation order, task 1) records these changes in `002-prd-user-auth.md` section 9 before any code changes. That task also updates sections 8 and 13.

## Both endpoints now require a signed-in user and a CSRF header

| Call | Before | After |
|------|--------|-------|
| `POST /api/chat` | Public | Needs the session cookie and an `X-XSRF-TOKEN` header |
| `DELETE /api/chat/{conversationId}` | Public | Needs the session cookie and an `X-XSRF-TOKEN` header |

## New and changed responses

| Status | Code | When | Applies to |
|--------|------|------|-----------|
| `401` | `UNAUTHENTICATED` | No session, or the session expired or was ended. Returned before any stream starts. JSON body, no `WWW-Authenticate` header, never a redirect. | both |
| `403` | `CSRF_INVALID` | The CSRF header is missing or wrong. Checked before authorization, so it can come before the `401`. | both |
| `404` | `CONVERSATION_NOT_FOUND` | `POST`: the identifier belongs to another user. `DELETE`: the identifier belongs to another user, or is unknown. | both |
| `429` | `RATE_LIMITED` | **Changed**: the limit (20 per minute) now applies per signed-in user, not per client address. The body and `Retry-After` header are unchanged. | `POST` |

## Changed behavior

- **`DELETE` of an unknown identifier** returned `204` in 001. It now returns `404`, so a user cannot tell an unknown identifier from one that belongs to someone else. The "New chat" button ignores the result, so users see no difference. Owner deletes still return `204`.
- **Ownership** is set by the first accepted `POST`. See [data-model.md](../data-model.md), Conversation ownership binding.
- **Memory** is kept separately per user and identifier (`userId:conversationId`). A client cannot see this in the API.
- **Sign-out** does not release the ownership binding. The owner's conversation is still there when the owner signs in again, subject to the idle expiry.

## New error codes for the shared error enum

The backend error enum (`ChatErrorCode`, which the API and the UI share) gains six codes. Chat endpoints return three of them. The other three are auth-only and appear only in the auth contract.

| Code | Used by | HTTP | Fixed message |
|------|---------|------|---------------|
| `UNAUTHENTICATED` | chat and auth | 401 | Your session has expired. Please sign in again. |
| `CSRF_INVALID` | chat and auth | 403 | Something went wrong with your request. Please try again. |
| `CONVERSATION_NOT_FOUND` | chat | 404 | This conversation is no longer available. Please start a new chat. |
| `INVALID_CREDENTIALS` | auth | 401 | Email or password is incorrect. |
| `EMAIL_UNAVAILABLE` | auth | 409 | This email address can't be used. Sign in, or contact support if you need help with your password. |
| `WEAK_PASSWORD` | auth | 400 | Choose a password of 12 to 128 characters that isn't a common password. |

The frontend `ChatErrorCode` type and the `FALLBACK_MESSAGES` record in `errorMessages.ts` gain the same six entries. Because that record is typed, the compiler enforces it.

The fixed messages for `INVALID_REQUEST` and `RATE_LIMITED` keep their current text on the chat endpoints. The auth endpoints send their own `INVALID_REQUEST` text, such as "Enter a valid email address.", so the chat composer text is not shown on the sign-up form.

## Error body

Shape: `{ "code": "...", "message": "...", "retryAfterSeconds": 12 }`, as in 001. `retryAfterSeconds` is set only for `RATE_LIMITED`.

On the chat endpoints the body never includes `field`. The field is added only by the auth endpoints, for validation errors.

The `401` and `403` bodies come from the security filter chain, so they are written by the entry point and the access-denied handler, not by `GlobalExceptionHandler`. They use the same JSON shape.

## SSE

No change to events. The intended behavior is that a session that ends while a reply is streaming does not cut the stream, because the user was authenticated when the stream began, and the next request returns `401`. This is not yet verified, because streamed replies are dispatched asynchronously and the security filter also checks asynchronous dispatches (research A-14). The `StreamingFlushTest` extension must confirm it (quickstart step 15). If the test shows the stream is cut, this contract must say so, and so must spec FR-015 and the clarification of 2026-11-28.

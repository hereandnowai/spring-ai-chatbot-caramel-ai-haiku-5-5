import { describe, expect, it } from 'vitest';
import { FALLBACK_MESSAGES } from '../../src/api/errorMessages';

/**
 * 002 contracts/chat-api-auth-changes.md: the frontend record mirrors the backend enum, so the six
 * authentication codes need the same fixed text here as in ChatErrorCode.
 */
describe('FALLBACK_MESSAGES authentication codes', () => {
  it('has the six auth codes with the exact contract text', () => {
    expect(FALLBACK_MESSAGES.UNAUTHENTICATED).toBe('Your session has expired. Please sign in again.');
    expect(FALLBACK_MESSAGES.CSRF_INVALID).toBe(
      'Something went wrong with your request. Please try again.',
    );
    expect(FALLBACK_MESSAGES.CONVERSATION_NOT_FOUND).toBe(
      'This conversation is no longer available. Please start a new chat.',
    );
    expect(FALLBACK_MESSAGES.INVALID_CREDENTIALS).toBe('Email or password is incorrect.');
    expect(FALLBACK_MESSAGES.EMAIL_UNAVAILABLE).toBe(
      "This email address can't be used. Sign in, or contact support if you need help with your password.",
    );
    expect(FALLBACK_MESSAGES.WEAK_PASSWORD).toBe(
      "Choose a password of 12 to 128 characters that isn't a common password.",
    );
  });
});

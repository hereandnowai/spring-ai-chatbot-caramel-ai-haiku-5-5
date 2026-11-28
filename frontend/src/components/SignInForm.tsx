import { useState } from 'react';
import type { FormEvent } from 'react';
import { AuthError } from '../auth/authClient';

interface Props {
  /** Resolves when the browser is signed in. Rejects with an AuthError carrying the server message. */
  onSubmit: (email: string, password: string) => Promise<void>;
  /**
   * Shows the sign-up form. Omitted where a sign-up link makes no sense, such as the expired-session
   * dialog, where the customer already has an account.
   */
  onSwitchToSignUp?: () => void;
}

const GENERIC_FAILURE = 'Something went wrong. Please try again.';

/**
 * Sign-in for a returning customer. A failure shows the server's message in one `role="alert"`
 * above the button. The message is the same for an unknown email and a wrong password (FR-008), so
 * the form never says which one it was. Password reset is not offered (002 FR-004): the hint is
 * plain text, with no link.
 */
export function SignInForm({ onSubmit, onSwitchToSignUp }: Props) {
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [formError, setFormError] = useState<string | null>(null);
  const [pending, setPending] = useState(false);

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (pending) {
      return;
    }
    setPending(true);
    setFormError(null);
    try {
      await onSubmit(email, password);
    } catch (error) {
      setFormError(error instanceof AuthError ? error.message : GENERIC_FAILURE);
    } finally {
      setPending(false);
    }
  }

  return (
    <section className="auth-panel" aria-labelledby="signin-heading">
      <h2 id="signin-heading">Sign in to your account</h2>
      <form className="auth-form" onSubmit={submit} noValidate>
        <div className="auth-form__field">
          <label htmlFor="signin-email">Email</label>
          <input
            id="signin-email"
            className="auth-form__input"
            type="email"
            autoComplete="email"
            value={email}
            onChange={(e) => setEmail(e.target.value)}
          />
        </div>

        <div className="auth-form__field">
          <label htmlFor="signin-password">Password</label>
          <input
            id="signin-password"
            className="auth-form__input"
            type="password"
            autoComplete="current-password"
            value={password}
            onChange={(e) => setPassword(e.target.value)}
          />
          <p className="auth-form__hint">Contact support to reset your password</p>
        </div>

        {formError !== null && (
          <p className="auth-form__error" role="alert">
            {formError}
          </p>
        )}

        <div className="auth-form__actions">
          <button type="submit" disabled={pending}>
            Sign in
          </button>
        </div>
      </form>

      {onSwitchToSignUp !== undefined && (
        <p className="auth-switch">
          New here?{' '}
          <button type="button" className="auth-switch__button" onClick={onSwitchToSignUp}>
            Create account
          </button>
        </p>
      )}
    </section>
  );
}

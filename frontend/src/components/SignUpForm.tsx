import { useState } from 'react';
import type { FormEvent } from 'react';
import { AuthError } from '../auth/authClient';

interface Props {
  /** Resolves when the account exists and the browser is signed in. Rejects with an AuthError. */
  onSubmit: (email: string, password: string) => Promise<void>;
  /** Shown only once the sign-in form exists (002 US2). Without it, the switch link is not rendered. */
  onSwitchToSignIn?: () => void;
}

type Field = 'email' | 'password';

const GENERIC_FAILURE = 'Something went wrong. Please try again.';

/**
 * Account creation. Each message from the server appears beside the field it belongs to, in a
 * `role="alert"` element that the input references with `aria-describedby` (002 FR-029, FR-030).
 * Native browser validation is off, so the wording shown is always the server's.
 */
export function SignUpForm({ onSubmit, onSwitchToSignIn }: Props) {
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [fieldErrors, setFieldErrors] = useState<Partial<Record<Field, string>>>({});
  const [formError, setFormError] = useState<string | null>(null);
  const [pending, setPending] = useState(false);

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (pending) {
      return;
    }
    setPending(true);
    setFieldErrors({});
    setFormError(null);
    try {
      await onSubmit(email, password);
    } catch (error) {
      if (error instanceof AuthError && error.field) {
        setFieldErrors({ [error.field]: error.message });
      } else {
        setFormError(error instanceof AuthError ? error.message : GENERIC_FAILURE);
      }
    } finally {
      setPending(false);
    }
  }

  const emailError = fieldErrors.email;
  const passwordError = fieldErrors.password;

  return (
    <section className="auth-panel" aria-labelledby="signup-heading">
      <h2 id="signup-heading">Create your account</h2>
      <form className="auth-form" onSubmit={submit} noValidate>
        <div className="auth-form__field">
          <label htmlFor="signup-email">Email</label>
          <input
            id="signup-email"
            className="auth-form__input"
            type="email"
            autoComplete="email"
            value={email}
            onChange={(e) => setEmail(e.target.value)}
            aria-invalid={emailError !== undefined}
            aria-describedby={emailError !== undefined ? 'signup-email-error' : undefined}
          />
          {emailError !== undefined && (
            <p id="signup-email-error" className="auth-form__error" role="alert">
              {emailError}
            </p>
          )}
        </div>

        <div className="auth-form__field">
          <label htmlFor="signup-password">Password</label>
          <input
            id="signup-password"
            className="auth-form__input"
            type="password"
            autoComplete="new-password"
            value={password}
            onChange={(e) => setPassword(e.target.value)}
            aria-invalid={passwordError !== undefined}
            aria-describedby={passwordError !== undefined ? 'signup-password-error' : 'signup-password-hint'}
          />
          {passwordError !== undefined ? (
            <p id="signup-password-error" className="auth-form__error" role="alert">
              {passwordError}
            </p>
          ) : (
            <p id="signup-password-hint" className="auth-form__hint">
              Use 12 to 128 characters. A passphrase of words works well.
            </p>
          )}
        </div>

        {formError !== null && (
          <p className="auth-form__error" role="alert">
            {formError}
          </p>
        )}

        <div className="auth-form__actions">
          <button type="submit" disabled={pending}>
            Create account
          </button>
        </div>
      </form>

      {onSwitchToSignIn !== undefined && (
        <p className="auth-switch">
          Already have an account?{' '}
          <button type="button" className="auth-switch__button" onClick={onSwitchToSignIn}>
            Sign in
          </button>
        </p>
      )}
    </section>
  );
}

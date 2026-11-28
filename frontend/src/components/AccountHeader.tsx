import { useAuth } from '../auth/AuthProvider';

interface Props {
  /** Called after sign-out has cleared the session, so the chat can drop its transcript. */
  onSignedOut?: () => void;
}

/**
 * The signed-in account: the email address and a Sign out button. Sign-out ends the server session
 * and clears the local state (AuthProvider). The email is shown as plain text.
 */
export function AccountHeader({ onSignedOut }: Props) {
  const { user, signOut } = useAuth();

  async function handleSignOut() {
    await signOut();
    onSignedOut?.();
  }

  return (
    <div className="account-header">
      <span className="account-header__email">{user?.email ?? ''}</span>
      <button type="button" className="account-header__sign-out" onClick={() => void handleSignOut()}>
        Sign out
      </button>
    </div>
  );
}

import { useEffect, useRef } from 'react';
import { useAuth } from '../auth/AuthProvider';
import { useChat } from '../hooks/useChat';
import { AccountHeader } from './AccountHeader';
import { Composer } from './Composer';
import { MessageList } from './MessageList';
import { NewChatButton } from './NewChatButton';
import { SignInForm } from './SignInForm';

interface Props {
  /** Called after sign-out. The transcript is cleared first, so nothing from this account stays on screen. */
  onSignedOut?: () => void;
}

export function ChatWindow({ onSignedOut }: Props = {}) {
  const { user, signIn } = useAuth();
  const { messages, phase, send, retry, reset, sessionExpired, draft, resumeSession } = useChat(user?.id ?? null);
  const idle = phase === 'idle';

  function handleSignedOut() {
    reset();
    onSignedOut?.();
  }

  async function signInAgain(email: string, password: string) {
    await signIn(email, password);
    resumeSession();
  }

  return (
    <section className="chat-window" aria-label="Caramel AI tech support chat">
      <header className="chat-window__header">
        <h1>Caramel AI Tech Support</h1>
        <NewChatButton onClick={reset} />
        <AccountHeader onSignedOut={handleSignedOut} />
      </header>
      <MessageList messages={messages} onRetry={idle ? (id) => void retry(id) : undefined} />
      <Composer disabled={!idle} draft={draft ?? null} onSend={send} />
      {sessionExpired && <SessionExpiredDialog onSignIn={signInAgain} />}
    </section>
  );
}

interface DialogProps {
  onSignIn: (email: string, password: string) => Promise<void>;
}

/**
 * Asks the customer to sign in again when the session ended during a chat (002 FR-015). It is a
 * native modal dialog, so focus stays inside it until sign-in, and the transcript stays visible
 * behind it. Escape does not dismiss it, because the customer must sign in before chatting again.
 */
function SessionExpiredDialog({ onSignIn }: DialogProps) {
  const ref = useRef<HTMLDialogElement>(null);

  useEffect(() => {
    const dialog = ref.current;
    if (dialog === null) {
      return;
    }
    const returnFocusTo = document.activeElement instanceof HTMLElement ? document.activeElement : null;
    if (typeof dialog.showModal === 'function') {
      dialog.showModal();
    } else {
      // Browsers without showModal still show the dialog, just without the modal backdrop.
      dialog.setAttribute('open', '');
    }
    dialog.querySelector<HTMLInputElement>('input')?.focus();
    return () => returnFocusTo?.focus();
  }, []);

  return (
    <dialog
      ref={ref}
      className="session-dialog"
      aria-labelledby="session-expired-heading"
      onCancel={(event) => event.preventDefault()}
    >
      <h2 id="session-expired-heading">Your session has expired</h2>
      <p>Sign in again to continue. Your message is kept in the box below the chat.</p>
      <SignInForm onSubmit={onSignIn} />
    </dialog>
  );
}

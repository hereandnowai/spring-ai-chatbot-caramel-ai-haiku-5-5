import { useChat } from '../hooks/useChat';
import { AccountHeader } from './AccountHeader';
import { Composer } from './Composer';
import { MessageList } from './MessageList';
import { NewChatButton } from './NewChatButton';

interface Props {
  /** Called after sign-out. The transcript is cleared first, so nothing from this account stays on screen. */
  onSignedOut?: () => void;
}

export function ChatWindow({ onSignedOut }: Props = {}) {
  const { messages, phase, send, retry, reset } = useChat();
  const idle = phase === 'idle';

  function handleSignedOut() {
    reset();
    onSignedOut?.();
  }

  return (
    <section className="chat-window" aria-label="Caramel AI tech support chat">
      <header className="chat-window__header">
        <h1>Caramel AI Tech Support</h1>
        <NewChatButton onClick={reset} />
        <AccountHeader onSignedOut={handleSignedOut} />
      </header>
      <MessageList messages={messages} onRetry={idle ? (id) => void retry(id) : undefined} />
      <Composer disabled={!idle} onSend={send} />
    </section>
  );
}

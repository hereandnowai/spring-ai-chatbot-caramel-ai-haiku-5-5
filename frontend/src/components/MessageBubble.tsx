import type { ChatMessage } from '../types/chat';
import { ErrorBanner } from './ErrorBanner';
import { MarkdownContent } from './MarkdownContent';
import { ThinkingBubble } from './ThinkingBubble';

interface Props {
  message: ChatMessage;
  /** Present only when a retry is allowed now (no reply is in progress). */
  onRetry?: (messageId: string) => void;
}

const LABELS: Record<ChatMessage['role'], string> = {
  user: 'You',
  assistant: 'Caramel AI support',
};

export function MessageBubble({ message, onRetry }: Props) {
  const isStopped = message.status === 'failed' || message.status === 'interrupted';
  const isAssistant = message.role === 'assistant';
  const Tag = isAssistant ? 'div' : 'p';
  // Reasoning is shown only for assistant replies, and only when there is visible text to show.
  const showThinking =
    message.role === 'assistant' &&
    message.thinkingStatus !== undefined &&
    (message.thinking ?? '').trim() !== '';

  return (
    <article className={`bubble bubble--${message.role}`} data-status={message.status}>
      <header className="bubble__label">{LABELS[message.role]}</header>
      {showThinking && message.thinkingStatus !== undefined && (
        <ThinkingBubble
          thinking={message.thinking ?? ''}
          status={message.thinkingStatus}
          startedAt={message.thinkingStartedAt}
          endedAt={message.thinkingEndedAt}
        />
      )}
      {(message.content !== '' || message.status === 'streaming') && (
        // Answers hold block Markdown (lists, tables, code), so they sit in a <div>. A <p> cannot
        // contain those elements. The customer's own text stays a plain <p>.
        <Tag className={isAssistant ? 'bubble__text markdown' : 'bubble__text'}>
          {isAssistant ? <MarkdownContent text={message.content} /> : message.content}
          {message.status === 'streaming' && (
            <span className="bubble__cursor" aria-hidden="true"> ▍</span>
          )}
        </Tag>
      )}
      {message.status === 'interrupted' && !message.error && (
        <p className="bubble__note">This reply was interrupted.</p>
      )}
      {message.error && (
        <ErrorBanner
          failure={message.error}
          onRetry={isStopped && onRetry ? () => onRetry(message.id) : undefined}
        />
      )}
      {!message.error && isStopped && onRetry && (
        <button type="button" onClick={() => onRetry(message.id)}>
          Retry
        </button>
      )}
    </article>
  );
}

import { fireEvent, render, screen, within } from '@testing-library/react';
import { describe, expect, it, vi } from 'vitest';
import { MessageBubble } from '../../src/components/MessageBubble';
import type { ChatMessage } from '../../src/types/chat';

const base: ChatMessage = {
  id: 'a1',
  role: 'assistant',
  content: 'A 429 means you hit a rate limit.',
  status: 'complete',
};

describe('MessageBubble thinking', () => {
  it('renders the thinking bubble above the answer text', () => {
    const { container } = render(
      <MessageBubble
        message={{
          ...base,
          thinking: 'The customer gets 429 after a burst.',
          thinkingStatus: 'done',
          thinkingStartedAt: 0,
          thinkingEndedAt: 5000,
        }}
      />,
    );

    const thinking = container.querySelector('.thinking');
    const answer = container.querySelector('.bubble__text');
    expect(thinking).not.toBeNull();
    expect(answer).not.toBeNull();
    expect(thinking!.compareDocumentPosition(answer!) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
    expect(screen.getByRole('button', { name: /Thought for 5 seconds/ })).toBeInTheDocument();
    expect(answer).toHaveTextContent('A 429 means you hit a rate limit.');
  });

  it('renders no thinking region when the thinking is empty', () => {
    const { container } = render(<MessageBubble message={{ ...base, thinking: '' }} />);
    expect(container.querySelector('.thinking')).toBeNull();
  });

  it('renders no thinking region when the thinking is only whitespace', () => {
    const { container } = render(
      <MessageBubble message={{ ...base, thinking: '  \n  ', thinkingStatus: 'done' }} />,
    );
    expect(container.querySelector('.thinking')).toBeNull();
  });

  it('renders a user message with no thinking bubble', () => {
    const { container } = render(
      <MessageBubble
        message={{
          id: 'u1',
          role: 'user',
          content: 'why 429?',
          status: 'complete',
          thinking: 'should never show',
          thinkingStatus: 'done',
        }}
      />,
    );
    expect(container.querySelector('.thinking')).toBeNull();
    expect(screen.queryByText('should never show')).toBeNull();
  });

  it('Stopped thinking bubble sits above the error banner, with Retry on the answer', () => {
    const onRetry = vi.fn();
    const { container } = render(
      <MessageBubble
        message={{
          ...base,
          content: '',
          status: 'failed',
          error: { code: 'TIMEOUT', message: 'The reply took too long. Please try again.' },
          thinking: 'Checking the limit.',
          thinkingStatus: 'stopped',
        }}
        onRetry={onRetry}
      />,
    );

    expect(screen.getByRole('button', { name: /Stopped/ })).toBeInTheDocument();
    const thinking = container.querySelector('.thinking');
    const alert = screen.getByRole('alert');
    expect(thinking!.compareDocumentPosition(alert) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();

    const retry = within(alert).getByRole('button', { name: 'Retry' });
    fireEvent.click(retry);
    expect(onRetry).toHaveBeenCalledWith('a1');
  });
});

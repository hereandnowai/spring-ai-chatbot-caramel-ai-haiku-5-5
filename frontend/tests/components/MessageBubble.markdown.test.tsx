import { render } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import { MessageBubble } from '../../src/components/MessageBubble';

describe('MessageBubble markdown', () => {
  it('renders an assistant answer as Markdown', () => {
    const { container } = render(
      <MessageBubble
        message={{ id: 'a1', role: 'assistant', content: 'This is **bold**.', status: 'complete' }}
      />,
    );

    expect(container.querySelector('strong')).toHaveTextContent('bold');
  });

  it('shows a user message with the Markdown syntax as literal text', () => {
    const { container } = render(
      <MessageBubble
        message={{ id: 'u1', role: 'user', content: 'Is **bold** allowed?', status: 'complete' }}
      />,
    );

    expect(container.querySelector('strong')).toBeNull();
    expect(container).toHaveTextContent('Is **bold** allowed?');
  });
});

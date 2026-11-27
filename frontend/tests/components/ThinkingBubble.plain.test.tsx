import { render } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import { ThinkingBubble } from '../../src/components/ThinkingBubble';

describe('ThinkingBubble plain text (FR-030)', () => {
  it('shows reasoning literally, with no Markdown or HTML elements', () => {
    const thinking = 'Use **bold** here.\n# heading\n<script>x</script>';

    const { container } = render(<ThinkingBubble thinking={thinking} status="streaming" />);

    expect(container).toHaveTextContent('**bold**');
    expect(container).toHaveTextContent('# heading');
    expect(container).toHaveTextContent('<script>x</script>');
    expect(container.querySelector('strong')).toBeNull();
    expect(container.querySelector('h1')).toBeNull();
    expect(container.querySelector('script')).toBeNull();
  });
});

import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import { MarkdownContent } from '../../src/components/MarkdownContent';

describe('MarkdownContent', () => {
  it('links', () => {
    const text =
      '[docs](https://example.com/docs) [plain](http://example.com/p) ' +
      '[mail](mailto:help@example.com) [bad](javascript:alert(1)) [ftp](ftp://example.com/x)';

    const { container } = render(<MarkdownContent text={text} />);

    const anchors = Array.from(container.querySelectorAll('a'));
    expect(anchors.map((a) => a.textContent)).toEqual(['docs', 'plain', 'mail']);
    for (const anchor of anchors) {
      expect(anchor).toHaveAttribute('target', '_blank');
      expect(anchor).toHaveAttribute('rel', 'noopener noreferrer');
    }
    expect(anchors[0]).toHaveAttribute('href', 'https://example.com/docs');
    expect(anchors[2]).toHaveAttribute('href', 'mailto:help@example.com');

    // Disallowed targets are shown as plain text, with no anchor and no javascript: href.
    expect(container).toHaveTextContent('bad');
    expect(container).toHaveTextContent('ftp');
    expect(container.innerHTML).not.toMatch(/javascript:/i);
    expect(container.innerHTML).not.toMatch(/ftp:\/\//i);
  });

  it('images', () => {
    const { container } = render(<MarkdownContent text="![logo](https://example.com/a.png)" />);

    // No <img> element, so the browser makes no request for the image.
    expect(container.querySelector('img')).toBeNull();
    expect(container).toHaveTextContent('logo');
  });

  it('raw HTML', () => {
    const alert = vi.spyOn(window, 'alert').mockImplementation(() => {});
    const text = '<img src=x onerror=alert(1)>\n\n<script>alert(1)</script>';

    const { container } = render(<MarkdownContent text={text} />);

    // Both strings are visible as text (SC-012), and neither becomes an element.
    expect(container).toHaveTextContent('<img src=x onerror=alert(1)>');
    expect(container).toHaveTextContent('<script>alert(1)</script>');
    expect(container.querySelector('img')).toBeNull();
    expect(container.querySelector('script')).toBeNull();
    expect(alert).not.toHaveBeenCalled();
    alert.mockRestore();
  });

  it('scroll wrapper', () => {
    const text = '| Plan | Limit |\n| --- | --- |\n| Free | 10 |\n\n```\ncode\n```';

    const { container } = render(<MarkdownContent text={text} />);

    expect(container.querySelector('table')?.closest('.scroll-x')).not.toBeNull();
    expect(container.querySelector('pre')?.closest('.scroll-x')).not.toBeNull();
  });

  it('copy button', async () => {
    const user = userEvent.setup();
    // Mock after userEvent.setup(), which installs its own clipboard stub on navigator.
    const writeText = vi.fn().mockResolvedValue(undefined);
    Object.defineProperty(navigator, 'clipboard', { value: { writeText }, configurable: true });

    render(<MarkdownContent text={'```python\nprint("hi")\n```'} />);

    const copy = screen.getByRole('button', { name: 'Copy code' });
    await user.tab();
    expect(copy).toHaveFocus();

    await user.click(copy);
    expect(writeText).toHaveBeenCalledWith('print("hi")');
    expect(screen.getByRole('status')).toHaveTextContent('Copied');
  });

  it('renders headings, lists, a table, inline code, and a code block as elements', () => {
    const text = [
      '# Rate limits',
      '',
      '1. Check the per-minute limit',
      '2. Add backoff',
      '',
      '- Use `retry-after`',
      '',
      '| Plan | Limit |',
      '| --- | --- |',
      '| Free | 10 |',
      '',
      '```python',
      'print("hi")',
      '```',
    ].join('\n');

    const { container } = render(<MarkdownContent text={text} />);

    expect(container.querySelector('h1')).toHaveTextContent('Rate limits');
    expect(container.querySelector('ol li')).toHaveTextContent('Check the per-minute limit');
    expect(container.querySelector('ul li')).toHaveTextContent('Use');
    expect(container.querySelector('table')).not.toBeNull();
    expect(container.querySelector('code')).toHaveTextContent('retry-after');
    expect(container.querySelector('pre code')).toHaveTextContent('print("hi")');
  });
});

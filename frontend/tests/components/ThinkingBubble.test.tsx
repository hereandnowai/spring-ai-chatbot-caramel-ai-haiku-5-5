import { fireEvent, render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import { ThinkingBubble, thinkingLabel } from '../../src/components/ThinkingBubble';

/**
 * jsdom has no layout, so the scroll metrics are stubbed on the region. Each field is a plain
 * value the test changes, and scrollTop is writable like a real element's.
 */
function stubScrollMetrics(el: HTMLElement) {
  const metrics = { scrollTop: 0, scrollHeight: 500, clientHeight: 100 };
  Object.defineProperty(el, 'scrollTop', {
    configurable: true,
    get: () => metrics.scrollTop,
    set: (value: number) => {
      metrics.scrollTop = value;
    },
  });
  Object.defineProperty(el, 'scrollHeight', { configurable: true, get: () => metrics.scrollHeight });
  Object.defineProperty(el, 'clientHeight', { configurable: true, get: () => metrics.clientHeight });
  return metrics;
}

function toggleOf(container: HTMLElement): HTMLButtonElement {
  const button = container.querySelector('button');
  if (!button) {
    throw new Error('no toggle button rendered');
  }
  return button;
}

function regionOf(container: HTMLElement): HTMLElement {
  const id = toggleOf(container).getAttribute('aria-controls');
  if (!id) {
    throw new Error('toggle has no aria-controls');
  }
  const region = document.getElementById(id);
  if (!region) {
    throw new Error(`no region with id ${id}`);
  }
  return region;
}

describe('ThinkingBubble', () => {
  it('is expanded while streaming and collapsed once the answer has started', () => {
    const { container, rerender } = render(
      <ThinkingBubble thinking="Checking limits." status="streaming" startedAt={0} />,
    );
    expect(toggleOf(container)).toHaveAttribute('aria-expanded', 'true');

    rerender(
      <ThinkingBubble thinking="Checking limits." status="done" startedAt={0} endedAt={5000} />,
    );
    expect(toggleOf(container)).toHaveAttribute('aria-expanded', 'false');
  });

  it('toggles with a mouse click, Enter, and Space', async () => {
    const user = userEvent.setup();
    const { container } = render(
      <ThinkingBubble thinking="Checking limits." status="done" startedAt={0} endedAt={5000} />,
    );
    const toggle = toggleOf(container);
    expect(toggle).toHaveAttribute('aria-expanded', 'false');

    await user.click(toggle);
    expect(toggle).toHaveAttribute('aria-expanded', 'true');

    toggle.focus();
    await user.keyboard('{Enter}');
    expect(toggle).toHaveAttribute('aria-expanded', 'false');

    await user.keyboard(' ');
    expect(toggle).toHaveAttribute('aria-expanded', 'true');
  });

  it('keeps the region out of screen-reader announcements and linked to the toggle', () => {
    const { container } = render(
      <ThinkingBubble thinking="Checking limits." status="streaming" startedAt={0} />,
    );
    const region = regionOf(container);
    expect(region).toHaveAttribute('aria-live', 'off');
    expect(region).toHaveTextContent('Checking limits.');
    expect(toggleOf(container).getAttribute('aria-controls')).toBe(region.id);
  });

  it('shows the reasoning as plain text', () => {
    const { container } = render(
      <ThinkingBubble thinking="<b>not bold</b>" status="streaming" startedAt={0} />,
    );
    expect(regionOf(container).querySelector('b')).toBeNull();
    expect(regionOf(container)).toHaveTextContent('<b>not bold</b>');
  });

  it('labels the streaming, timed, and stopped states', () => {
    expect(thinkingLabel('streaming', 0, undefined)).toBe('Thinking...');
    expect(thinkingLabel('done', 0, 5000)).toBe('Thought for 5 seconds');
    expect(thinkingLabel('done', 0, 1000)).toBe('Thought for 1 second');
    expect(thinkingLabel('stopped', 0, undefined)).toBe('Stopped');
  });

  it('follows the newest text while streaming until the customer scrolls up', () => {
    const { container, rerender } = render(
      <ThinkingBubble thinking="a" status="streaming" startedAt={0} />,
    );
    const region = regionOf(container);
    const metrics = stubScrollMetrics(region);

    // New text while the customer is at the bottom: the region follows it down.
    metrics.scrollHeight = 600;
    rerender(<ThinkingBubble thinking="ab" status="streaming" startedAt={0} />);
    expect(metrics.scrollTop).toBe(600);

    // The customer scrolls up inside the region. Following stops.
    metrics.scrollTop = 100;
    fireEvent.scroll(region);

    metrics.scrollHeight = 700;
    rerender(<ThinkingBubble thinking="abc" status="streaming" startedAt={0} />);
    expect(metrics.scrollTop).toBe(100);
  });

  it('shows the label on the toggle', () => {
    render(<ThinkingBubble thinking="x" status="done" startedAt={0} endedAt={5000} />);
    expect(screen.getByRole('button')).toHaveTextContent('Thought for 5 seconds');
  });
});

import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import { Composer } from '../../src/components/Composer';

describe('Composer draft (002 FR-015)', () => {
  it('shows the draft text when the draft prop changes', () => {
    const onSend = vi.fn();
    const { rerender } = render(<Composer disabled={false} draft={null} onSend={onSend} />);
    expect(screen.getByRole('textbox')).toHaveValue('');

    rerender(<Composer disabled={false} draft="why do I get a 429 error?" onSend={onSend} />);

    expect(screen.getByRole('textbox')).toHaveValue('why do I get a 429 error?');
  });

  it('clears the textarea when the kept draft is sent', async () => {
    const onSend = vi.fn();
    const { rerender } = render(<Composer disabled={false} draft={null} onSend={onSend} />);
    rerender(<Composer disabled={false} draft="follow-up" onSend={onSend} />);

    await userEvent.click(screen.getByRole('button', { name: 'Send' }));

    expect(onSend).toHaveBeenCalledWith('follow-up');
    expect(screen.getByRole('textbox')).toHaveValue('');
  });

  it('restores the same text again on a later expiry, after the draft was cleared', () => {
    const onSend = vi.fn();
    const { rerender } = render(<Composer disabled={false} draft="follow-up" onSend={onSend} />);
    rerender(<Composer disabled={false} draft={null} onSend={onSend} />);
    rerender(<Composer disabled={false} draft="follow-up" onSend={onSend} />);

    expect(screen.getByRole('textbox')).toHaveValue('follow-up');
  });
});

import { render, screen, within } from '@testing-library/react';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { ChatWindow } from '../../src/components/ChatWindow';

const { chat } = vi.hoisted(() => ({
  chat: {
    messages: [] as unknown[],
    phase: 'idle',
    send: vi.fn(),
    retry: vi.fn(),
    reset: vi.fn(),
    sessionExpired: false,
    draft: null as string | null,
    resumeSession: vi.fn(),
  },
}));

vi.mock('../../src/auth/AuthProvider', () => ({
  useAuth: () => ({
    status: 'signedIn',
    user: { id: 'u-1', email: 'ana@example.com' },
    signUp: vi.fn(),
    signIn: vi.fn(),
    signOut: vi.fn(),
  }),
}));

vi.mock('../../src/hooks/useChat', () => ({
  useChat: () => chat,
}));

describe('ChatWindow when the session has expired (002 FR-015, A-18)', () => {
  beforeEach(() => {
    chat.messages = [{ id: 'm1', role: 'user', content: 'first question', status: 'complete' }];
    chat.sessionExpired = false;
    chat.draft = null;
    chat.resumeSession.mockReset();
  });

  it('shows no sign-in dialog while the session is valid', () => {
    render(<ChatWindow />);

    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
  });

  it('opens a modal dialog with the expiry heading and the sign-in form over the kept transcript', () => {
    chat.sessionExpired = true;
    chat.draft = 'follow-up';

    render(<ChatWindow />);

    const dialog = screen.getByRole('dialog', { name: 'Your session has expired' });
    expect(dialog).toHaveAttribute('open');
    expect(within(dialog).getByRole('heading', { name: 'Sign in to your account' })).toBeInTheDocument();
    expect(screen.getByText('first question')).toBeInTheDocument();
  });

  it('moves focus into the dialog when it opens', () => {
    chat.sessionExpired = true;

    render(<ChatWindow />);

    const dialog = screen.getByRole('dialog', { name: 'Your session has expired' });
    expect(dialog.contains(document.activeElement)).toBe(true);
  });
});

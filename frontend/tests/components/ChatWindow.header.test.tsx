import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { ChatWindow } from '../../src/components/ChatWindow';

const { signOut, reset } = vi.hoisted(() => ({ signOut: vi.fn(), reset: vi.fn() }));

vi.mock('../../src/auth/AuthProvider', () => ({
  useAuth: () => ({
    status: 'signedIn',
    user: { id: 'u-1', email: 'ana@example.com' },
    signUp: vi.fn(),
    signIn: vi.fn(),
    signOut,
  }),
}));

vi.mock('../../src/hooks/useChat', () => ({
  useChat: () => ({
    messages: [],
    phase: 'idle',
    send: vi.fn(),
    retry: vi.fn(),
    reset,
  }),
}));

describe('ChatWindow header', () => {
  beforeEach(() => {
    signOut.mockReset();
    signOut.mockResolvedValue(undefined);
    reset.mockReset();
  });

  it('shows the account email and Sign out beside the New chat button', () => {
    render(<ChatWindow />);

    const header = screen.getByText('ana@example.com').closest('header');
    expect(header).not.toBeNull();
    expect(within(header as HTMLElement).getByRole('button', { name: 'Sign out' })).toBeInTheDocument();
    expect(within(header as HTMLElement).getByRole('button', { name: 'New chat' })).toBeInTheDocument();
  });

  it('Sign out signs the user out and calls onSignedOut so the transcript clears', async () => {
    const onSignedOut = vi.fn();
    render(<ChatWindow onSignedOut={onSignedOut} />);

    await userEvent.click(screen.getByRole('button', { name: 'Sign out' }));

    await waitFor(() => expect(onSignedOut).toHaveBeenCalledTimes(1));
    expect(signOut).toHaveBeenCalledTimes(1);
    expect(reset).toHaveBeenCalledTimes(1);
  });
});

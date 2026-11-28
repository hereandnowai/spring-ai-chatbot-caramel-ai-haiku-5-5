import { act, render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import * as authClient from '../../src/auth/authClient';
import { AuthProvider, useAuth } from '../../src/auth/AuthProvider';

vi.mock('../../src/auth/authClient', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../../src/auth/authClient')>();
  return { ...actual, me: vi.fn(), register: vi.fn() };
});

/** Shows the auth state, and offers a sign-up button, inside the provider. */
function Probe() {
  const { status, user, signUp } = useAuth();
  return (
    <div>
      <span data-testid="status">{status}</span>
      <span data-testid="email">{user?.email ?? ''}</span>
      <button type="button" onClick={() => void signUp('ana@example.com', 'correct-horse-battery-staple-42')}>
        Sign up
      </button>
    </div>
  );
}

describe('AuthProvider', () => {
  beforeEach(() => {
    vi.mocked(authClient.me).mockReset();
    vi.mocked(authClient.register).mockReset();
  });

  it('starts in loading while the session is being checked', () => {
    vi.mocked(authClient.me).mockReturnValue(new Promise(() => {}));

    render(
      <AuthProvider>
        <Probe />
      </AuthProvider>,
    );

    expect(screen.getByTestId('status')).toHaveTextContent('loading');
  });

  it('becomes signedOut when me() reports no session', async () => {
    vi.mocked(authClient.me).mockResolvedValue(null);

    render(
      <AuthProvider>
        <Probe />
      </AuthProvider>,
    );

    await waitFor(() => expect(screen.getByTestId('status')).toHaveTextContent('signedOut'));
    expect(screen.getByTestId('email')).toHaveTextContent('');
  });

  it('signUp moves to signedIn and exposes the email', async () => {
    vi.mocked(authClient.me).mockResolvedValue(null);
    vi.mocked(authClient.register).mockResolvedValue({ id: 'u-1', email: 'ana@example.com' });

    render(
      <AuthProvider>
        <Probe />
      </AuthProvider>,
    );
    await waitFor(() => expect(screen.getByTestId('status')).toHaveTextContent('signedOut'));

    await act(async () => {
      await userEvent.click(screen.getByRole('button', { name: 'Sign up' }));
    });

    expect(authClient.register).toHaveBeenCalledWith('ana@example.com', 'correct-horse-battery-staple-42');
    expect(screen.getByTestId('status')).toHaveTextContent('signedIn');
    expect(screen.getByTestId('email')).toHaveTextContent('ana@example.com');
  });
});

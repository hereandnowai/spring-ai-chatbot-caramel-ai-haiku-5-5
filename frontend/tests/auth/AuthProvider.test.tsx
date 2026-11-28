import { act, render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import * as authClient from '../../src/auth/authClient';
import { AuthProvider, useAuth } from '../../src/auth/AuthProvider';

vi.mock('../../src/auth/authClient', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../../src/auth/authClient')>();
  return { ...actual, me: vi.fn(), register: vi.fn(), login: vi.fn(), logout: vi.fn() };
});

/** Shows the auth state, and offers sign-up, sign-in, and sign-out buttons, inside the provider. */
function Probe() {
  const { status, user, signUp, signIn, signOut } = useAuth();
  return (
    <div>
      <span data-testid="status">{status}</span>
      <span data-testid="email">{user?.email ?? ''}</span>
      <button type="button" onClick={() => void signUp('ana@example.com', 'correct-horse-battery-staple-42')}>
        Sign up
      </button>
      <button
        type="button"
        onClick={() => void signIn('ana@example.com', 'correct-horse-battery-staple-42').catch(() => undefined)}
      >
        Sign in
      </button>
      <button type="button" onClick={() => void signOut()}>
        Sign out
      </button>
    </div>
  );
}

describe('AuthProvider', () => {
  beforeEach(() => {
    vi.mocked(authClient.me).mockReset();
    vi.mocked(authClient.register).mockReset();
    vi.mocked(authClient.login).mockReset();
    vi.mocked(authClient.logout).mockReset();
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

  it('signIn moves to signedIn and exposes the email', async () => {
    vi.mocked(authClient.me).mockResolvedValue(null);
    vi.mocked(authClient.login).mockResolvedValue({ id: 'u-1', email: 'ana@example.com' });

    render(
      <AuthProvider>
        <Probe />
      </AuthProvider>,
    );
    await waitFor(() => expect(screen.getByTestId('status')).toHaveTextContent('signedOut'));

    await act(async () => {
      await userEvent.click(screen.getByRole('button', { name: 'Sign in' }));
    });

    expect(authClient.login).toHaveBeenCalledWith('ana@example.com', 'correct-horse-battery-staple-42');
    expect(screen.getByTestId('status')).toHaveTextContent('signedIn');
    expect(screen.getByTestId('email')).toHaveTextContent('ana@example.com');
  });

  it('a failed signIn rejects and stays signedOut, so the form can show the message', async () => {
    vi.mocked(authClient.me).mockResolvedValue(null);
    vi.mocked(authClient.login).mockRejectedValue(new Error('Email or password is incorrect.'));

    render(
      <AuthProvider>
        <Probe />
      </AuthProvider>,
    );
    await waitFor(() => expect(screen.getByTestId('status')).toHaveTextContent('signedOut'));

    await act(async () => {
      await userEvent.click(screen.getByRole('button', { name: 'Sign in' }));
    });

    expect(screen.getByTestId('status')).toHaveTextContent('signedOut');
    expect(screen.getByTestId('email')).toHaveTextContent('');
  });

  it('signOut calls logout, moves to signedOut, and calls onSignedOut so the chat can clear', async () => {
    vi.mocked(authClient.me).mockResolvedValue({ id: 'u-1', email: 'ana@example.com' });
    vi.mocked(authClient.logout).mockResolvedValue(undefined);
    const onSignedOut = vi.fn();

    render(
      <AuthProvider onSignedOut={onSignedOut}>
        <Probe />
      </AuthProvider>,
    );
    await waitFor(() => expect(screen.getByTestId('status')).toHaveTextContent('signedIn'));

    await act(async () => {
      await userEvent.click(screen.getByRole('button', { name: 'Sign out' }));
    });

    expect(authClient.logout).toHaveBeenCalledTimes(1);
    expect(screen.getByTestId('status')).toHaveTextContent('signedOut');
    expect(screen.getByTestId('email')).toHaveTextContent('');
    expect(onSignedOut).toHaveBeenCalledTimes(1);
  });
});

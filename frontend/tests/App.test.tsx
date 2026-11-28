import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import * as authClient from '../src/auth/authClient';
import App from '../src/App';

vi.mock('../src/auth/authClient', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../src/auth/authClient')>();
  return { ...actual, me: vi.fn(), register: vi.fn() };
});

describe('App', () => {
  beforeEach(() => {
    vi.mocked(authClient.me).mockReset();
    vi.mocked(authClient.register).mockReset();
  });

  it('shows a busy indicator and neither form nor chat while the session is checked', () => {
    vi.mocked(authClient.me).mockReturnValue(new Promise(() => {}));

    render(<App />);

    expect(screen.getByRole('status')).toHaveTextContent('Checking your session');
    expect(screen.queryByRole('heading', { name: 'Create your account' })).not.toBeInTheDocument();
    expect(screen.queryByRole('region', { name: 'Caramel AI tech support chat' })).not.toBeInTheDocument();
  });

  it('shows the sign-up form when there is no session', async () => {
    vi.mocked(authClient.me).mockResolvedValue(null);

    render(<App />);

    expect(await screen.findByRole('heading', { name: 'Create your account' })).toBeInTheDocument();
    expect(screen.queryByRole('region', { name: 'Caramel AI tech support chat' })).not.toBeInTheDocument();
  });

  it('shows the chat after a successful sign-up', async () => {
    vi.mocked(authClient.me).mockResolvedValue(null);
    vi.mocked(authClient.register).mockResolvedValue({ id: 'u-1', email: 'ana@example.com' });

    render(<App />);
    await screen.findByRole('heading', { name: 'Create your account' });

    await userEvent.type(screen.getByLabelText('Email'), 'ana@example.com');
    await userEvent.type(screen.getByLabelText('Password'), 'correct-horse-battery-staple-42');
    await userEvent.click(screen.getByRole('button', { name: 'Create account' }));

    await waitFor(() =>
      expect(screen.getByRole('region', { name: 'Caramel AI tech support chat' })).toBeInTheDocument(),
    );
    expect(screen.queryByRole('heading', { name: 'Create your account' })).not.toBeInTheDocument();
  });
});

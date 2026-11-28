import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { AccountHeader } from '../../src/components/AccountHeader';

const { signOut } = vi.hoisted(() => ({ signOut: vi.fn() }));

vi.mock('../../src/auth/AuthProvider', () => ({
  useAuth: () => ({
    status: 'signedIn',
    user: { id: 'u-1', email: 'ana@example.com' },
    signUp: vi.fn(),
    signIn: vi.fn(),
    signOut,
  }),
}));

describe('AccountHeader', () => {
  beforeEach(() => {
    signOut.mockReset();
    signOut.mockResolvedValue(undefined);
  });

  it('shows the signed-in user email and a Sign out button', () => {
    render(<AccountHeader />);

    expect(screen.getByText('ana@example.com')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Sign out' })).toBeInTheDocument();
  });

  it('clicking Sign out calls signOut', async () => {
    render(<AccountHeader />);

    await userEvent.click(screen.getByRole('button', { name: 'Sign out' }));

    await waitFor(() => expect(signOut).toHaveBeenCalledTimes(1));
  });
});

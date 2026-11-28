import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import { AuthError } from '../../src/auth/authClient';
import { SignUpForm } from '../../src/components/SignUpForm';

const PASSWORD = 'correct-horse-battery-staple-42';

describe('SignUpForm', () => {
  it('has labeled email and password fields with autocomplete values', () => {
    render(<SignUpForm onSubmit={vi.fn()} onSwitchToSignIn={vi.fn()} />);

    const email = screen.getByLabelText('Email');
    const password = screen.getByLabelText('Password');
    expect(email).toHaveAttribute('autocomplete', 'email');
    expect(password).toHaveAttribute('autocomplete', 'new-password');
  });

  it('submitting calls onSubmit with the email and password', async () => {
    const onSubmit = vi.fn().mockResolvedValue(undefined);
    render(<SignUpForm onSubmit={onSubmit} onSwitchToSignIn={vi.fn()} />);

    await userEvent.type(screen.getByLabelText('Email'), 'ana@example.com');
    await userEvent.type(screen.getByLabelText('Password'), PASSWORD);
    await userEvent.click(screen.getByRole('button', { name: 'Create account' }));

    expect(onSubmit).toHaveBeenCalledWith('ana@example.com', PASSWORD);
  });

  it('shows a password error next to the password field in a role="alert" element', async () => {
    const message = "Choose a password of 12 to 128 characters that isn't a common password.";
    const onSubmit = vi.fn().mockRejectedValue(
      new AuthError({ code: 'WEAK_PASSWORD', message, field: 'password' }),
    );
    render(<SignUpForm onSubmit={onSubmit} onSwitchToSignIn={vi.fn()} />);

    await userEvent.type(screen.getByLabelText('Email'), 'ana@example.com');
    await userEvent.type(screen.getByLabelText('Password'), 'short');
    await userEvent.click(screen.getByRole('button', { name: 'Create account' }));

    await waitFor(() => expect(screen.getByRole('alert')).toHaveTextContent(message));
    const password = screen.getByLabelText('Password');
    expect(password).toHaveAccessibleDescription(message);
  });

  it('a "Sign in" button calls onSwitchToSignIn', async () => {
    const onSwitchToSignIn = vi.fn();
    render(<SignUpForm onSubmit={vi.fn()} onSwitchToSignIn={onSwitchToSignIn} />);

    await userEvent.click(screen.getByRole('button', { name: 'Sign in' }));

    expect(onSwitchToSignIn).toHaveBeenCalledTimes(1);
  });
});

import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import { AuthError } from '../../src/auth/authClient';
import { SignInForm } from '../../src/components/SignInForm';

const PASSWORD = 'correct-horse-battery-staple-42';

describe('SignInForm', () => {
  it('has labeled email and password fields with autocomplete values', () => {
    render(<SignInForm onSubmit={vi.fn()} onSwitchToSignUp={vi.fn()} />);

    expect(screen.getByLabelText('Email')).toHaveAttribute('autocomplete', 'email');
    expect(screen.getByLabelText('Password')).toHaveAttribute('autocomplete', 'current-password');
  });

  it('submitting calls onSubmit with the email and password', async () => {
    const onSubmit = vi.fn().mockResolvedValue(undefined);
    render(<SignInForm onSubmit={onSubmit} onSwitchToSignUp={vi.fn()} />);

    await userEvent.type(screen.getByLabelText('Email'), 'ana@example.com');
    await userEvent.type(screen.getByLabelText('Password'), PASSWORD);
    await userEvent.click(screen.getByRole('button', { name: 'Sign in' }));

    await waitFor(() => expect(onSubmit).toHaveBeenCalledWith('ana@example.com', PASSWORD));
  });

  it('a failed sign-in shows the server message in an alert, not a field error', async () => {
    const onSubmit = vi.fn().mockRejectedValue(
      new AuthError({ code: 'INVALID_CREDENTIALS', message: 'Email or password is incorrect.' }),
    );
    render(<SignInForm onSubmit={onSubmit} onSwitchToSignUp={vi.fn()} />);

    await userEvent.type(screen.getByLabelText('Email'), 'ana@example.com');
    await userEvent.type(screen.getByLabelText('Password'), 'wrong-password-value');
    await userEvent.click(screen.getByRole('button', { name: 'Sign in' }));

    const alert = await screen.findByRole('alert');
    expect(alert).toHaveTextContent('Email or password is incorrect');
  });

  it('shows the reset hint as plain text, not a link', () => {
    render(<SignInForm onSubmit={vi.fn()} onSwitchToSignUp={vi.fn()} />);

    const hint = screen.getByText('Contact support to reset your password');
    expect(hint.closest('a')).toBeNull();
    expect(screen.queryByRole('link')).toBeNull();
  });

  it('the Create account button calls onSwitchToSignUp', async () => {
    const onSwitchToSignUp = vi.fn();
    render(<SignInForm onSubmit={vi.fn()} onSwitchToSignUp={onSwitchToSignUp} />);

    await userEvent.click(screen.getByRole('button', { name: 'Create account' }));

    expect(onSwitchToSignUp).toHaveBeenCalledTimes(1);
  });
});

import { createContext, useCallback, useContext, useEffect, useMemo, useState } from 'react';
import type { ReactNode } from 'react';
import { login, logout, me, register } from './authClient';
import type { AuthUser } from './authClient';

/**
 * `loading` until the first `/api/auth/me` answers, so a signed-in user never sees the sign-in form
 * flash (002 data model). `signedOut` shows the sign-in form. `signedIn` shows the chat.
 */
export type AuthStatus = 'loading' | 'signedOut' | 'signedIn';

export interface AuthState {
  status: AuthStatus;
  user: AuthUser | null;
  /** Rejects with an AuthError, so the form can show the message next to its field. */
  signUp: (email: string, password: string) => Promise<void>;
  /** Rejects with an AuthError on a wrong password or unknown email. The state stays signedOut. */
  signIn: (email: string, password: string) => Promise<void>;
  /**
   * Ends the server session, then clears the local state. The local state is cleared even if the
   * server request fails, so the customer is not left on a chat they chose to leave. The server
   * session then ends at its idle limit.
   */
  signOut: () => Promise<void>;
}

export interface AuthProviderProps {
  children: ReactNode;
  /** Called after sign-out clears the local state, so the chat state can be dropped (002 A-18). */
  onSignedOut?: () => void;
}

const AuthContext = createContext<AuthState | null>(null);

export function AuthProvider({ children, onSignedOut }: AuthProviderProps) {
  const [status, setStatus] = useState<AuthStatus>('loading');
  const [user, setUser] = useState<AuthUser | null>(null);

  useEffect(() => {
    let active = true;
    me()
      .then((current) => {
        if (!active) {
          return;
        }
        setUser(current);
        setStatus(current === null ? 'signedOut' : 'signedIn');
      })
      .catch(() => {
        // The session could not be checked. Show the sign-in path rather than a blank screen.
        if (active) {
          setStatus('signedOut');
        }
      });
    return () => {
      active = false;
    };
  }, []);

  const signUp = useCallback(async (email: string, password: string) => {
    const account = await register(email, password);
    setUser(account);
    setStatus('signedIn');
  }, []);

  const signIn = useCallback(async (email: string, password: string) => {
    const account = await login(email, password);
    setUser(account);
    setStatus('signedIn');
  }, []);

  const signOut = useCallback(async () => {
    try {
      await logout();
    } catch {
      // The server request failed. The local state is still cleared below. The session ends at its
      // idle limit. The error text is not logged, so no request detail leaves the browser.
      console.warn('Sign-out request failed. The local session was cleared.');
    }
    setUser(null);
    setStatus('signedOut');
    onSignedOut?.();
  }, [onSignedOut]);

  const value = useMemo<AuthState>(
    () => ({ status, user, signUp, signIn, signOut }),
    [status, user, signUp, signIn, signOut],
  );

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth(): AuthState {
  const value = useContext(AuthContext);
  if (value === null) {
    throw new Error('useAuth must be used inside AuthProvider');
  }
  return value;
}

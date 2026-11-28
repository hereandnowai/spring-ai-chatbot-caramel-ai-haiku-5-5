import { createContext, useCallback, useContext, useEffect, useMemo, useState } from 'react';
import type { ReactNode } from 'react';
import { me, register } from './authClient';
import type { AuthUser } from './authClient';

/**
 * `loading` until the first `/api/auth/me` answers, so a signed-in user never sees the sign-up form
 * flash (002 data model). `signedOut` shows the sign-up form. `signedIn` shows the chat.
 */
export type AuthStatus = 'loading' | 'signedOut' | 'signedIn';

export interface AuthState {
  status: AuthStatus;
  user: AuthUser | null;
  /** Rejects with an AuthError, so the form can show the message next to its field. */
  signUp: (email: string, password: string) => Promise<void>;
}

const AuthContext = createContext<AuthState | null>(null);

export function AuthProvider({ children }: { children: ReactNode }) {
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

  const value = useMemo<AuthState>(() => ({ status, user, signUp }), [status, user, signUp]);

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth(): AuthState {
  const value = useContext(AuthContext);
  if (value === null) {
    throw new Error('useAuth must be used inside AuthProvider');
  }
  return value;
}

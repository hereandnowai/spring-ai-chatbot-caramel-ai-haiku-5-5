import { useState } from 'react';
import { AuthProvider, useAuth } from './auth/AuthProvider';
import { ChatWindow } from './components/ChatWindow';
import { SignInForm } from './components/SignInForm';
import { SignUpForm } from './components/SignUpForm';

/**
 * The two forms a visitor can choose between. The choice lives here, not in `AuthGate`, so each
 * sign-out mounts this afresh and starts on the sign-in form (002 US2). There is no router.
 */
function SignedOutScreen() {
  const { signIn, signUp } = useAuth();
  const [showSignUp, setShowSignUp] = useState(false);

  return (
    <main className="auth-screen">
      <h1 className="auth-screen__brand">Caramel AI Tech Support</h1>
      {showSignUp ? (
        <SignUpForm onSubmit={signUp} onSwitchToSignIn={() => setShowSignUp(false)} />
      ) : (
        <SignInForm onSubmit={signIn} onSwitchToSignUp={() => setShowSignUp(true)} />
      )}
    </main>
  );
}

/**
 * Chooses the screen from the auth state: a busy indicator while the session is checked, the
 * sign-in or sign-up form for a visitor, and the chat for a signed-in user (002 A-18).
 */
function AuthGate() {
  const { status } = useAuth();

  if (status === 'loading') {
    return (
      <main className="auth-screen">
        <p className="auth-busy" role="status" aria-busy="true">
          Checking your session
        </p>
      </main>
    );
  }

  if (status === 'signedOut') {
    return <SignedOutScreen />;
  }

  return <ChatWindow />;
}

export default function App() {
  return (
    <AuthProvider>
      <AuthGate />
    </AuthProvider>
  );
}

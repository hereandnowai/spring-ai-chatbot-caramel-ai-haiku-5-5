import { AuthProvider, useAuth } from './auth/AuthProvider';
import { ChatWindow } from './components/ChatWindow';
import { SignUpForm } from './components/SignUpForm';

/**
 * Chooses the screen from the auth state: a busy indicator while the session is checked, the
 * sign-up form for a visitor, and the chat for a signed-in user (002 A-18). There is no router.
 */
function AuthGate() {
  const { status, signUp } = useAuth();

  if (status === 'loading') {
    return (
      <main className="auth-screen">
        <p className="auth-busy" role="status">
          Checking your session
        </p>
      </main>
    );
  }

  if (status === 'signedOut') {
    return (
      <main className="auth-screen">
        <h1 className="auth-screen__brand">Caramel AI Tech Support</h1>
        <SignUpForm onSubmit={signUp} />
      </main>
    );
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

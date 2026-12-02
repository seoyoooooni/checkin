import type { ReactNode } from 'react';
import '../pages/login.css';

export function AuthLayout({ children }: { children: ReactNode }) {
  return (
    <div className="login">
      <main className="login-box">
        <img src="/logo.png" alt="PulseIn" className="login-logo" />
        {children}
      </main>
      <p className="login-copy">© 2026 PulseIn</p>
    </div>
  );
}

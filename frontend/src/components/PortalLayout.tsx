import type { ReactNode } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { homePathOf, useAuth } from '../auth/AuthContext';
import { NotificationButton } from './NotificationButton';

export function PortalLayout({ children }: { children: ReactNode }) {
  const { user, logout } = useAuth();
  const navigate = useNavigate();

  return (
    <div className="portal">
      <header className="portal-header">
        <div className="portal-header-inner">
          <Link to={user ? homePathOf(user) : '/'} className="portal-brand">
            <img src="/logo.png" alt="PulseIn" className="portal-logo" />
          </Link>
          <span className="portal-spacer" />
          {user && <NotificationButton />}
          {user && (
            <span className="user-name num">
              {user.name}
              {user.number && <span className="user-number">{user.number}</span>}
            </span>
          )}
          <button
            className="logout-btn"
            onClick={async () => {
              await logout();
              navigate('/login', { replace: true });
            }}
          >
            로그아웃
          </button>
        </div>
      </header>
      <main className="portal-main">{children}</main>
    </div>
  );
}

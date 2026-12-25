import { Navigate, Outlet, useLocation } from 'react-router-dom';
import { useAuth } from '../features/auth/session/authContext';
import { hasRole } from '../features/auth/model/types';
import { loginPathWithReturnTo } from '../features/auth/returnTo';

function CheckingSession() {
  return (
    <div
      role="status"
      aria-live="polite"
      className="flex min-h-dvh items-center justify-center bg-offwhite px-5 text-sm text-ink-muted"
    >
      <span className="inline-flex items-center gap-2">
        <span
          aria-hidden="true"
          className="size-2.5 animate-pulse rounded-full bg-butter"
        />
        Checking your session…
      </span>
    </div>
  );
}

/**
 * Protects the account/cart/checkout areas. Guests are redirected to login
 * with a sanitised returnTo, and the bootstrapping state never flashes the
 * protected content.
 */
export function RequireAuth() {
  const { status } = useAuth();
  const location = useLocation();

  if (status === 'bootstrapping') {
    return <CheckingSession />;
  }
  if (status !== 'authenticated') {
    return (
      <Navigate
        to={loginPathWithReturnTo(location.pathname, location.search)}
        replace
      />
    );
  }
  return <Outlet />;
}

interface RequireRoleProps {
  role: string;
  fallbackPath?: string;
}

/**
 * Additional role gate for the admin route tree. Guests are sent to login;
 * authenticated users without the role are redirected away.
 */
export function RequireRole({ role, fallbackPath = '/' }: RequireRoleProps) {
  const { status, user } = useAuth();
  const location = useLocation();

  if (status === 'bootstrapping') {
    return <CheckingSession />;
  }
  if (status !== 'authenticated' || user === null) {
    return (
      <Navigate
        to={loginPathWithReturnTo(location.pathname, location.search)}
        replace
      />
    );
  }
  if (!hasRole(user, role)) {
    return <Navigate to={fallbackPath} replace />;
  }
  return <Outlet />;
}

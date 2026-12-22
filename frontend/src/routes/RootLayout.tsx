import { useEffect } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { Outlet, useLocation, useNavigate } from 'react-router-dom';
import { onSessionExpired } from '../features/auth/session/authSession';
import {
  isProtectedPath,
  loginPathWithReturnTo,
} from '../features/auth/returnTo';

/**
 * Root route layout. When a refresh fails on a protected page the in-memory
 * session is already cleared by the HTTP layer; this bridge clears cached
 * queries and redirects to login with a sanitised returnTo.
 */
export function RootLayout() {
  const navigate = useNavigate();
  const location = useLocation();
  const queryClient = useQueryClient();

  useEffect(() => {
    const unsubscribe = onSessionExpired(() => {
      if (isProtectedPath(location.pathname)) {
        queryClient.clear();
        navigate(loginPathWithReturnTo(location.pathname, location.search), {
          replace: true,
        });
      }
    });
    return unsubscribe;
  }, [navigate, location.pathname, location.search, queryClient]);

  return <Outlet />;
}

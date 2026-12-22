import {
  useCallback,
  useEffect,
  useMemo,
  useState,
  useSyncExternalStore,
  type ReactNode,
} from 'react';
import { logoutAccount } from '../api/auth';
import { resetCartBadge } from '../../cart/cartBadge';
import type { AuthResponse } from '../model/types';
import {
  clearSession,
  getSessionSnapshot,
  setSession,
  subscribeSession,
  type SessionSnapshot,
} from './authSession';
import {
  AuthContext,
  bootstrapOnce,
  type AuthContextValue,
  type AuthStatus,
} from './authContext';

export function AuthProvider({ children }: { children: ReactNode }) {
  const snapshot: SessionSnapshot = useSyncExternalStore(
    subscribeSession,
    getSessionSnapshot,
    getSessionSnapshot,
  );
  const [bootstrapped, setBootstrapped] = useState(false);

  useEffect(() => {
    let active = true;
    bootstrapOnce()
      .catch(() => {
        clearSession();
        resetCartBadge();
      })
      .finally(() => {
        if (active) {
          setBootstrapped(true);
        }
      });
    return () => {
      active = false;
    };
  }, []);

  const establishSession = useCallback((response: AuthResponse) => {
    setSession(response.accessToken, response.user);
  }, []);

  const endSession = useCallback(async () => {
    try {
      await logoutAccount();
    } catch {
      // Local state is always cleared even if the server session already ended.
    } finally {
      clearSession();
      resetCartBadge();
    }
  }, []);

  const status: AuthStatus = !bootstrapped
    ? 'bootstrapping'
    : snapshot.user !== null && snapshot.accessToken !== null
      ? 'authenticated'
      : 'guest';

  const value = useMemo<AuthContextValue>(
    () => ({
      status,
      user: snapshot.user,
      accessToken: snapshot.accessToken,
      establishSession,
      endSession,
    }),
    [status, snapshot.user, snapshot.accessToken, establishSession, endSession],
  );

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

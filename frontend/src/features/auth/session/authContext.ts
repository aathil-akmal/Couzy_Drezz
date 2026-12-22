import { createContext, useContext } from 'react';
import { refreshOnce } from '../../../lib/axios';
import type { AuthResponse, AuthUser } from '../model/types';

export type AuthStatus = 'bootstrapping' | 'authenticated' | 'guest';

export interface AuthContextValue {
  status: AuthStatus;
  user: AuthUser | null;
  accessToken: string | null;
  establishSession: (response: AuthResponse) => void;
  endSession: () => Promise<void>;
}

export const AuthContext = createContext<AuthContextValue | null>(null);

let bootstrapPromise: Promise<AuthResponse> | null = null;

/** One shared bootstrap refresh even under React StrictMode double effects. */
export function bootstrapOnce(): Promise<AuthResponse> {
  if (!bootstrapPromise) {
    bootstrapPromise = refreshOnce().catch((error: unknown) => {
      bootstrapPromise = null;
      throw error;
    });
  }
  return bootstrapPromise;
}

export function resetAuthBootstrapForTests(): void {
  bootstrapPromise = null;
}

export function useAuth(): AuthContextValue {
  const value = useContext(AuthContext);
  if (value === null) {
    throw new Error('useAuth must be used within AuthProvider.');
  }
  return value;
}

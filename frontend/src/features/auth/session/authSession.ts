import type { AuthUser } from '../model/types';

/**
 * In-memory session store. The access token and user summary live only in
 * JavaScript memory (never localStorage/sessionStorage); the refresh token is
 * an HttpOnly cookie the browser never exposes to scripts.
 */
export interface SessionSnapshot {
  accessToken: string | null;
  user: AuthUser | null;
}

type Listener = () => void;
type SessionExpiredListener = () => void;

let snapshot: SessionSnapshot = { accessToken: null, user: null };
const listeners = new Set<Listener>();
const expiredListeners = new Set<SessionExpiredListener>();

const emit = () => {
  listeners.forEach((listener) => listener());
};

export function getSessionSnapshot(): SessionSnapshot {
  return snapshot;
}

export function getAccessToken(): string | null {
  return snapshot.accessToken;
}

export function setSession(accessToken: string, user: AuthUser): void {
  snapshot = { accessToken, user };
  emit();
}

export function clearSession(): void {
  if (snapshot.accessToken === null && snapshot.user === null) {
    return;
  }
  snapshot = { accessToken: null, user: null };
  emit();
}

export function subscribeSession(listener: Listener): () => void {
  listeners.add(listener);
  return () => {
    listeners.delete(listener);
  };
}

export function onSessionExpired(listener: SessionExpiredListener): () => void {
  expiredListeners.add(listener);
  return () => {
    expiredListeners.delete(listener);
  };
}

export function notifySessionExpired(): void {
  expiredListeners.forEach((listener) => listener());
}

/** Clears all in-memory session state between test cases. */
export function resetAuthSessionForTests(): void {
  snapshot = { accessToken: null, user: null };
  expiredListeners.clear();
  emit();
}

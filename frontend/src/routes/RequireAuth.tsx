/**
 * Route guard placeholder for the storefront/customer area.
 * Real session-based protection arrives with Phase 1 (identity and access).
 * Until then it deliberately refuses to render so it cannot be mistaken for a
 * working guard.
 */
export function RequireAuth(): never {
  throw new Error('RequireAuth is not implemented until Phase 1.');
}

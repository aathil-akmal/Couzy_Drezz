/**
 * Role guard placeholder for the admin area.
 * Real role-based protection arrives with Phase 1 (identity and access).
 * Until then it deliberately refuses to render so it cannot be mistaken for a
 * working guard.
 */
export function RequireRole(): never {
  throw new Error('RequireRole is not implemented until Phase 1.');
}

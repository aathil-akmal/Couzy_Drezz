import { useMutation, useQueryClient } from '@tanstack/react-query';
import { Link, useNavigate } from 'react-router-dom';
import { useAuth } from '../../features/auth/session/authContext';
import { hasRole, ROLE_ADMIN } from '../../features/auth/model/types';

const secondaryLinkClass =
  'inline-flex min-h-touch items-center justify-center rounded-pill border border-line bg-white/70 px-4 text-sm font-medium text-ink transition-colors hover:bg-white';

/**
 * Minimal Phase 1 auth placeholder for the landing header. Phase 2 replaces it
 * with the real storefront header navigation.
 */
export function LandingAuthNav() {
  const { status, user, endSession } = useAuth();
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const logout = useMutation({
    mutationFn: endSession,
    onSettled: () => {
      queryClient.clear();
      navigate('/', { replace: true });
    },
  });

  if (status === 'bootstrapping') {
    return null;
  }

  if (status === 'guest' || user === null) {
    return (
      <nav
        aria-label="Account"
        className="flex flex-wrap items-center justify-end gap-2"
      >
        <Link to="/login" className={secondaryLinkClass}>
          Sign in
        </Link>
        <Link
          to="/register"
          className="inline-flex min-h-touch items-center justify-center rounded-pill border border-ink bg-ink px-4 text-sm font-medium text-white transition-colors hover:bg-ink/90"
        >
          Create account
        </Link>
      </nav>
    );
  }

  return (
    <nav
      aria-label="Account"
      className="flex flex-wrap items-center justify-end gap-2"
    >
      <Link to="/account/profile" className={secondaryLinkClass}>
        Account
      </Link>
      {hasRole(user, ROLE_ADMIN) ? (
        <Link to="/admin" className={secondaryLinkClass}>
          Admin
        </Link>
      ) : null}
      <button
        type="button"
        onClick={() => logout.mutate()}
        disabled={logout.isPending}
        className="inline-flex min-h-touch items-center justify-center rounded-pill border border-ink px-4 text-sm font-medium text-ink transition-colors hover:bg-ink hover:text-white disabled:opacity-60"
      >
        {logout.isPending ? 'Signing out…' : 'Sign out'}
      </button>
    </nav>
  );
}

import { useMutation, useQueryClient } from '@tanstack/react-query';
import { Link, NavLink, Outlet, useNavigate } from 'react-router-dom';
import { useAuth } from '../../features/auth/session/authContext';
import { hasRole, ROLE_ADMIN } from '../../features/auth/model/types';

const navLinkClass = ({ isActive }: { isActive: boolean }) =>
  `inline-flex min-h-touch items-center rounded-pill px-4 text-sm font-medium transition-colors ${
    isActive ? 'bg-ink text-white' : 'text-ink hover:bg-white/80'
  }`;

export function AccountShell() {
  const { status, user, endSession } = useAuth();
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const authenticated = status === 'authenticated' && user !== null;

  const logout = useMutation({
    mutationFn: endSession,
    onSettled: () => {
      queryClient.clear();
      navigate('/', { replace: true });
    },
  });

  return (
    <div className="relative flex min-h-dvh flex-col overflow-hidden bg-offwhite text-ink">
      <div
        aria-hidden="true"
        className="pointer-events-none absolute -top-24 -right-20 size-72 rounded-full bg-blush/60 blur-3xl sm:size-96"
      />
      <div
        aria-hidden="true"
        className="pointer-events-none absolute bottom-0 -left-24 size-64 rounded-full bg-lilac/50 blur-3xl"
      />

      <a
        href="#main-content"
        className="sr-only rounded-soft bg-ink px-4 py-2 text-white focus:not-sr-only focus:absolute focus:top-3 focus:left-3 focus:z-50"
      >
        Skip to content
      </a>

      <header className="relative mx-auto w-full max-w-3xl px-5 py-5 sm:px-8">
        <div className="flex flex-wrap items-center justify-between gap-3 rounded-soft border border-line bg-white/80 px-4 py-3 shadow-sm backdrop-blur-sm sm:px-5">
          <Link
            to="/"
            className="inline-flex min-h-touch items-center font-display text-xl font-semibold tracking-tight text-ink"
          >
            Couzy Drezz
          </Link>

          <nav
            aria-label="Account"
            className="flex flex-wrap items-center gap-1.5"
          >
            {authenticated ? (
              <>
                <NavLink to="/account/profile" className={navLinkClass}>
                  Profile
                </NavLink>
                <NavLink to="/account/password" className={navLinkClass}>
                  Password
                </NavLink>
                <NavLink to="/account/addresses" className={navLinkClass}>
                  Addresses
                </NavLink>
                <NavLink to="/account/orders" className={navLinkClass}>
                  Orders
                </NavLink>
                {hasRole(user, ROLE_ADMIN) ? (
                  <NavLink to="/admin" className={navLinkClass}>
                    Admin
                  </NavLink>
                ) : null}
                <button
                  type="button"
                  onClick={() => logout.mutate()}
                  disabled={logout.isPending}
                  className="inline-flex min-h-touch items-center rounded-pill border border-ink px-4 text-sm font-medium text-ink transition-colors hover:bg-ink hover:text-white disabled:opacity-60"
                >
                  {logout.isPending ? 'Signing out…' : 'Sign out'}
                </button>
              </>
            ) : status === 'guest' ? (
              <>
                <NavLink to="/login" className={navLinkClass}>
                  Sign in
                </NavLink>
                <NavLink
                  to="/register"
                  className="inline-flex min-h-touch items-center rounded-pill border border-ink bg-ink px-4 text-sm font-medium text-white transition-colors hover:bg-ink/90"
                >
                  Create account
                </NavLink>
              </>
            ) : null}
          </nav>
        </div>
        {authenticated ? (
          <p className="mt-3 px-1 text-xs text-ink-muted">
            Signed in as {user.email}
          </p>
        ) : null}
      </header>

      <main
        id="main-content"
        className="relative mx-auto flex w-full max-w-3xl flex-1 flex-col px-5 py-6 sm:px-8 sm:py-10"
      >
        <Outlet />
      </main>

      <footer className="relative mx-auto w-full max-w-3xl px-5 pb-8 text-xs text-ink-subtle sm:px-8">
        <p>© {new Date().getFullYear()} Couzy Drezz · Colombo, Sri Lanka</p>
      </footer>
    </div>
  );
}

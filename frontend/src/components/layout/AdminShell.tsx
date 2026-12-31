import { useMutation, useQueryClient } from '@tanstack/react-query';
import { Link, NavLink, Outlet, useNavigate } from 'react-router-dom';
import { useAuth } from '../../features/auth/session/authContext';

export function AdminShell() {
  const { user, endSession } = useAuth();
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const logout = useMutation({
    mutationFn: endSession,
    onSettled: () => {
      queryClient.clear();
      navigate('/', { replace: true });
    },
  });

  return (
    <div className="flex min-h-dvh flex-col bg-offwhite text-ink">
      <a
        href="#admin-main"
        className="sr-only rounded-soft bg-ink px-4 py-2 text-white focus:not-sr-only focus:absolute focus:top-3 focus:left-3 focus:z-50"
      >
        Skip to content
      </a>
      <header className="border-b border-line bg-ink text-white">
        <div className="mx-auto flex w-full max-w-6xl flex-wrap items-center justify-between gap-3 px-5 py-3 sm:px-8">
          <div className="flex flex-wrap items-center gap-x-5 gap-y-1">
            <Link
              to="/admin"
              className="inline-flex min-h-touch items-center font-display text-lg font-semibold tracking-tight"
            >
              Couzy Drezz Admin
            </Link>
            <nav
              aria-label="Admin"
              className="flex flex-wrap items-center gap-1"
            >
              {[
                { to: '/admin', label: 'Dashboard', end: true },
                { to: '/admin/products', label: 'Products', end: false },
                { to: '/admin/categories', label: 'Categories', end: false },
                {
                  to: '/admin/attributes',
                  label: 'Colours & sizes',
                  end: false,
                },
                { to: '/admin/inventory', label: 'Inventory', end: false },
                { to: '/admin/orders', label: 'Orders', end: false },
                { to: '/admin/payments', label: 'Payments', end: false },
                { to: '/admin/refunds', label: 'Refunds', end: false },
              ].map((item) => (
                <NavLink
                  key={item.to}
                  to={item.to}
                  end={item.end}
                  className={({ isActive }) =>
                    `inline-flex min-h-touch items-center rounded-pill px-3 text-sm font-medium transition-colors ${
                      isActive
                        ? 'bg-white text-ink'
                        : 'text-white/85 hover:bg-white/10 hover:text-white'
                    }`
                  }
                >
                  {item.label}
                </NavLink>
              ))}
            </nav>
          </div>
          <div className="flex flex-wrap items-center gap-2 text-sm">
            {user ? (
              <span className="px-1 text-white/75">{user.email}</span>
            ) : null}
            <Link
              to="/"
              className="inline-flex min-h-touch items-center rounded-pill border border-white/40 px-4 text-sm font-medium text-white transition-colors hover:bg-white/10"
            >
              Storefront
            </Link>
            <button
              type="button"
              onClick={() => logout.mutate()}
              disabled={logout.isPending}
              className="inline-flex min-h-touch items-center rounded-pill bg-white px-4 text-sm font-medium text-ink transition-colors hover:bg-white/90 disabled:opacity-60"
            >
              {logout.isPending ? 'Signing out…' : 'Sign out'}
            </button>
          </div>
        </div>
      </header>

      <main
        id="admin-main"
        className="mx-auto flex w-full max-w-6xl flex-1 flex-col px-5 py-6 sm:px-8 sm:py-8"
      >
        <Outlet />
      </main>
    </div>
  );
}

export default AdminShell;

import { useRef, useSyncExternalStore, useState, type FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { Link, NavLink, useNavigate } from 'react-router-dom';
import { useAuth } from '../../features/auth/session/authContext';
import { hasRole, ROLE_ADMIN } from '../../features/auth/model/types';
import { loginPathWithReturnTo } from '../../features/auth/returnTo';
import { CartDrawer } from '../../features/cart/components/CartDrawer';
import {
  getCartBadgeCount,
  subscribeCartBadge,
} from '../../features/cart/cartBadge';
import { useCartQuery } from '../../features/cart/hooks/useCart';
import { useCategories } from '../../features/catalog/hooks/useCatalog';

const pillLinkClass =
  'inline-flex min-h-touch items-center justify-center rounded-pill border border-line bg-white/80 px-4 text-sm font-medium text-ink transition-colors hover:bg-white';

const primaryLinkClass =
  'inline-flex min-h-touch items-center justify-center rounded-pill border border-ink bg-ink px-4 text-sm font-medium text-white transition-colors hover:bg-ink/90';

const departmentClass = ({ isActive }: { isActive: boolean }) =>
  `inline-flex min-h-touch items-center rounded-pill px-3.5 text-sm font-medium transition-colors ${
    isActive ? 'bg-ink text-white' : 'text-ink hover:bg-white/80'
  }`;

function BagIcon() {
  return (
    <svg
      aria-hidden="true"
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth="1.7"
      className="size-5"
    >
      <path
        d="M6 8h12l1 12H5L6 8Z"
        strokeLinecap="round"
        strokeLinejoin="round"
      />
      <path d="M9 8V6a3 3 0 0 1 6 0v2" strokeLinecap="round" />
    </svg>
  );
}

function BagButton() {
  const { status } = useAuth();
  const navigate = useNavigate();
  const authenticated = status === 'authenticated';
  const [open, setOpen] = useState(false);
  const bagButtonRef = useRef<HTMLButtonElement>(null);
  // Fetching the server cart keeps the header badge in sync after sign-in,
  // cart mutations and across tabs/pages.
  useCartQuery(authenticated);
  const count = useSyncExternalStore(
    subscribeCartBadge,
    getCartBadgeCount,
    getCartBadgeCount,
  );
  const label =
    count > 0
      ? `Shopping bag (${count} ${count === 1 ? 'item' : 'items'})`
      : 'Shopping bag, empty';
  const className =
    'relative inline-flex min-h-touch min-w-touch items-center justify-center rounded-pill border border-line bg-white/80 px-3 text-ink transition-colors hover:bg-white';

  if (!authenticated) {
    return (
      <button
        type="button"
        aria-label={label}
        onClick={() => navigate(loginPathWithReturnTo('/cart'))}
        className={className}
      >
        <BagIcon />
      </button>
    );
  }

  return (
    <>
      <button
        ref={bagButtonRef}
        type="button"
        aria-label={label}
        aria-haspopup="dialog"
        aria-expanded={open}
        onClick={() => setOpen(true)}
        className={className}
      >
        <BagIcon />
        {count > 0 ? (
          <span
            aria-hidden="true"
            className="absolute -top-1 -right-1 inline-flex min-w-5 items-center justify-center rounded-pill bg-ink px-1 text-xs font-medium text-white"
          >
            {count}
          </span>
        ) : null}
      </button>
      <CartDrawer
        open={open}
        onClose={() => setOpen(false)}
        returnFocusRef={bagButtonRef}
      />
    </>
  );
}

function AccountNavigation() {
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
        <Link to="/login" className={pillLinkClass}>
          Sign in
        </Link>
        <Link to="/register" className={primaryLinkClass}>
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
      <Link to="/account/profile" className={pillLinkClass}>
        Account
      </Link>
      {hasRole(user, ROLE_ADMIN) ? (
        <Link to="/admin" className={pillLinkClass}>
          Admin
        </Link>
      ) : null}
      <button
        type="button"
        onClick={() => logout.mutate()}
        disabled={logout.isPending}
        className={primaryLinkClass}
      >
        {logout.isPending ? 'Signing out…' : 'Sign out'}
      </button>
    </nav>
  );
}

/**
 * Storefront header: category-tree department links, product search,
 * session-aware account actions and the server-backed shopping bag drawer.
 */
export function StoreHeader() {
  const navigate = useNavigate();
  const categories = useCategories();
  const [menuOpen, setMenuOpen] = useState(false);
  const [searchTerm, setSearchTerm] = useState('');
  const departments = categories.data ?? [];

  const onSearch = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    const term = searchTerm.trim();
    setMenuOpen(false);
    navigate(term ? `/shop?q=${encodeURIComponent(term)}` : '/shop');
  };

  return (
    <header className="relative z-20 border-b border-line bg-offwhite/90 backdrop-blur-sm">
      <div className="mx-auto w-full max-w-6xl px-5 py-3 sm:px-8">
        <div className="flex flex-wrap items-center gap-x-3 gap-y-2">
          <Link
            to="/"
            className="inline-flex min-h-touch items-center font-display text-xl font-semibold tracking-tight text-ink"
          >
            Couzy Drezz
          </Link>

          <button
            type="button"
            onClick={() => setMenuOpen((open) => !open)}
            aria-expanded={menuOpen}
            aria-controls="store-departments"
            className="inline-flex min-h-touch items-center rounded-pill border border-line bg-white/80 px-4 text-sm font-medium text-ink md:hidden"
          >
            {menuOpen ? 'Close menu' : 'Menu'}
          </button>

          <form
            role="search"
            onSubmit={onSearch}
            className="order-last flex w-full items-center gap-2 sm:order-none sm:ml-3 sm:w-auto sm:max-w-xs sm:flex-1"
          >
            <label htmlFor="store-search" className="sr-only">
              Search products
            </label>
            <input
              id="store-search"
              type="search"
              value={searchTerm}
              onChange={(event) => setSearchTerm(event.target.value)}
              placeholder="Search pieces…"
              className="min-h-touch w-full min-w-0 rounded-pill border border-line bg-white px-4 text-sm text-ink placeholder:text-ink-subtle focus-visible:border-ink"
            />
            <button
              type="submit"
              className="inline-flex min-h-touch min-w-touch items-center justify-center rounded-pill border border-ink bg-ink px-4 text-sm font-medium text-white transition-colors hover:bg-ink/90"
            >
              Search
            </button>
          </form>

          <div className="ml-auto flex flex-wrap items-center justify-end gap-2">
            <BagButton />
            <AccountNavigation />
          </div>
        </div>

        <nav
          id="store-departments"
          aria-label="Departments"
          className={`${menuOpen ? 'flex' : 'hidden'} mt-3 flex-col gap-1 border-t border-line pt-3 md:mt-2 md:flex md:flex-row md:flex-wrap md:items-center md:gap-1 md:border-t-0 md:pt-1`}
        >
          <NavLink to="/shop" end className={departmentClass}>
            Shop all
          </NavLink>
          {departments.map((department) => (
            <NavLink
              key={department.id}
              to={`/category/${department.slug}`}
              className={departmentClass}
            >
              {department.name}
            </NavLink>
          ))}
        </nav>
      </div>
    </header>
  );
}

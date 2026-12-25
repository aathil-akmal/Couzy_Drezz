import { Link } from 'react-router-dom';
import { useCategories } from '../../features/catalog/hooks/useCatalog';
import { StoreHealthStatus } from './StoreHealthStatus';

/** Storefront footer with department shortcuts and API status. */
export function StoreFooter() {
  const categories = useCategories();
  const departments = categories.data ?? [];

  return (
    <footer className="relative mt-auto border-t border-line bg-offwhite/80">
      <div className="mx-auto grid w-full max-w-6xl gap-8 px-5 py-10 sm:px-8 md:grid-cols-[1.4fr_1fr_1fr]">
        <div>
          <p className="font-display text-xl font-semibold tracking-tight text-ink">
            Couzy Drezz
          </p>
          <p className="mt-2 max-w-sm text-sm leading-relaxed text-ink-muted">
            Considered clothing, softly made. Easy silhouettes, pastel ease and
            everyday pieces from Colombo, Sri Lanka.
          </p>
        </div>

        <nav aria-label="Footer shop">
          <p className="text-xs font-medium tracking-[0.16em] text-ink-subtle uppercase">
            Shop
          </p>
          <ul className="mt-3 flex flex-col gap-1 text-sm">
            <li>
              <Link
                to="/shop"
                className="inline-flex min-h-touch items-center rounded-pill text-ink hover:text-ink-muted"
              >
                All pieces
              </Link>
            </li>
            {departments.map((department) => (
              <li key={department.id}>
                <Link
                  to={`/category/${department.slug}`}
                  className="inline-flex min-h-touch items-center rounded-pill text-ink hover:text-ink-muted"
                >
                  {department.name}
                </Link>
              </li>
            ))}
          </ul>
        </nav>

        <div>
          <p className="text-xs font-medium tracking-[0.16em] text-ink-subtle uppercase">
            Storefront status
          </p>
          <div className="mt-3">
            <StoreHealthStatus />
          </div>
          <p className="mt-4 text-xs text-ink-subtle">
            © {new Date().getFullYear()} Couzy Drezz · Colombo, Sri Lanka
          </p>
        </div>
      </div>
    </footer>
  );
}

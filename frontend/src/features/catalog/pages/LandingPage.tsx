import { Link } from 'react-router-dom';
import { ProductCard } from '../../../components/common/ProductCard';
import {
  EmptyState,
  ErrorState,
  ProductGridSkeleton,
} from '../../../components/common/States';
import { StoreFooter } from '../../../components/layout/StoreFooter';
import { StoreHeader } from '../../../components/layout/StoreHeader';
import { useCategories, useProducts } from '../hooks/useCatalog';

const featuredParams = { sort: 'featured' as const, pageSize: 4 };

export function LandingPage() {
  const categories = useCategories();
  const featured = useProducts(featuredParams);
  const departments = categories.data ?? [];

  return (
    <div className="relative flex min-h-dvh flex-col overflow-hidden bg-offwhite text-ink">
      <a
        href="#store-main"
        className="sr-only rounded-soft bg-ink px-4 py-2 text-white focus:not-sr-only focus:absolute focus:top-3 focus:left-3 focus:z-50"
      >
        Skip to content
      </a>

      <div
        aria-hidden="true"
        className="pointer-events-none absolute -top-24 -right-20 size-72 rounded-full bg-blush/70 blur-3xl sm:size-96"
      />
      <div
        aria-hidden="true"
        className="pointer-events-none absolute top-1/3 -left-24 size-64 rounded-full bg-lilac/60 blur-3xl sm:size-80"
      />
      <div
        aria-hidden="true"
        className="pointer-events-none absolute -bottom-24 right-1/4 size-64 rounded-full bg-butter/60 blur-3xl"
      />

      <StoreHeader />

      <main
        id="store-main"
        className="relative mx-auto flex w-full max-w-6xl flex-1 flex-col gap-14 px-5 py-10 sm:px-8 sm:py-14"
      >
        <section aria-labelledby="hero-heading" className="max-w-3xl">
          <p className="inline-flex items-center gap-2 rounded-pill bg-white/80 px-3.5 py-1.5 text-xs font-medium tracking-[0.16em] text-ink-muted uppercase shadow-sm ring-1 ring-line">
            <span
              aria-hidden="true"
              className="size-1.5 rounded-full bg-blush"
            />
            Considered clothing
          </p>
          <h1
            id="hero-heading"
            className="mt-5 font-display text-5xl leading-[0.98] font-medium tracking-tight text-balance sm:text-7xl"
          >
            Softly made.
            <span className="block italic text-ink/80">Quietly bold.</span>
          </h1>
          <p className="mt-5 max-w-xl text-base leading-relaxed text-ink-muted sm:text-lg">
            A small wardrobe of easy silhouettes, pastel ease and everyday
            pieces — made to be worn, re-worn and loved.
          </p>
          <div className="mt-7 flex flex-wrap gap-3">
            <Link
              to="/shop"
              className="inline-flex min-h-touch items-center justify-center rounded-pill border border-ink bg-ink px-6 text-base font-medium text-white transition-colors hover:bg-ink/90"
            >
              Shop the collection
            </Link>
            <Link
              to="/shop?sort=featured"
              className="inline-flex min-h-touch items-center justify-center rounded-pill border border-line bg-white/80 px-6 text-base font-medium text-ink transition-colors hover:bg-white"
            >
              Browse featured
            </Link>
          </div>
        </section>

        <section aria-labelledby="departments-heading">
          <div className="flex flex-wrap items-end justify-between gap-3">
            <div>
              <p className="text-xs font-medium tracking-[0.16em] text-ink-muted uppercase">
                Departments
              </p>
              <h2
                id="departments-heading"
                className="mt-1 font-display text-3xl font-medium tracking-tight"
              >
                Find your department
              </h2>
            </div>
            <Link
              to="/shop"
              className="inline-flex min-h-touch items-center rounded-pill px-3 text-sm font-medium text-ink underline decoration-line underline-offset-4 hover:decoration-ink"
            >
              View all pieces
            </Link>
          </div>

          {categories.isPending ? (
            <div
              role="status"
              aria-live="polite"
              className="mt-6 flex flex-col gap-3"
            >
              <span className="sr-only">Loading departments…</span>
              <div className="grid gap-4 sm:grid-cols-3">
                {Array.from({ length: 3 }, (_, index) => (
                  <div
                    key={index}
                    aria-hidden="true"
                    className="h-36 animate-pulse rounded-soft bg-white/70"
                  />
                ))}
              </div>
            </div>
          ) : categories.isError ? (
            <div className="mt-6">
              <ErrorState
                title="We couldn’t load the departments."
                onRetry={() => void categories.refetch()}
                retrying={categories.isFetching}
              />
            </div>
          ) : departments.length === 0 ? (
            <div className="mt-6">
              <EmptyState title="Departments are on their way">
                The collection is being prepared. Explore all pieces in the
                shop.
              </EmptyState>
            </div>
          ) : (
            <ul className="mt-6 grid gap-4 sm:grid-cols-3">
              {departments.map((department, index) => (
                <li key={department.id}>
                  <Link
                    to={`/category/${department.slug}`}
                    className="group flex h-full flex-col justify-between gap-4 rounded-soft border border-line bg-white/90 p-5 shadow-sm transition-shadow hover:shadow-md"
                  >
                    <div>
                      <span
                        aria-hidden="true"
                        className={`mb-3 block h-1.5 w-10 rounded-pill ${
                          ['bg-blush', 'bg-sage', 'bg-butter', 'bg-lilac'][
                            index % 4
                          ]
                        }`}
                      />
                      <h3 className="font-display text-2xl font-medium tracking-tight">
                        {department.name}
                      </h3>
                      {department.description ? (
                        <p className="mt-1.5 line-clamp-2 text-sm text-ink-muted">
                          {department.description}
                        </p>
                      ) : null}
                    </div>
                    <span className="inline-flex items-center gap-1 text-sm font-medium text-ink">
                      Shop {department.name}
                      <span
                        aria-hidden="true"
                        className="transition-transform group-hover:translate-x-0.5"
                      >
                        →
                      </span>
                    </span>
                  </Link>
                </li>
              ))}
            </ul>
          )}
        </section>

        <section aria-labelledby="featured-heading">
          <div className="flex flex-wrap items-end justify-between gap-3">
            <div>
              <p className="text-xs font-medium tracking-[0.16em] text-ink-muted uppercase">
                Featured
              </p>
              <h2
                id="featured-heading"
                className="mt-1 font-display text-3xl font-medium tracking-tight"
              >
                Pieces we love right now
              </h2>
            </div>
            <Link
              to="/shop?sort=featured"
              className="inline-flex min-h-touch items-center rounded-pill px-3 text-sm font-medium text-ink underline decoration-line underline-offset-4 hover:decoration-ink"
            >
              See featured
            </Link>
          </div>

          <div className="mt-6">
            {featured.isPending ? (
              <div role="status" aria-live="polite">
                <span className="sr-only">Loading featured pieces…</span>
                <ProductGridSkeleton count={4} />
              </div>
            ) : featured.isError ? (
              <ErrorState
                title="We couldn’t load featured pieces."
                onRetry={() => void featured.refetch()}
                retrying={featured.isFetching}
              />
            ) : featured.data.items.length === 0 ? (
              <EmptyState title="New pieces are on their way">
                Nothing is featured yet. Browse the full shop to see what is
                available.
              </EmptyState>
            ) : (
              <div className="grid grid-cols-2 gap-4 sm:gap-5 lg:grid-cols-4">
                {featured.data.items.map((product) => (
                  <ProductCard key={product.id} product={product} />
                ))}
              </div>
            )}
          </div>
        </section>
      </main>

      <StoreFooter />
    </div>
  );
}

export default LandingPage;

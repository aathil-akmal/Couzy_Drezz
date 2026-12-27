import { useEffect, useState, type FormEvent } from 'react';
import { Link, useParams, useSearchParams } from 'react-router-dom';
import { Pagination } from '../../../components/common/Pagination';
import { ProductCard } from '../../../components/common/ProductCard';
import {
  EmptyState,
  ErrorState,
  ProductGridSkeleton,
} from '../../../components/common/States';
import { StoreFooter } from '../../../components/layout/StoreFooter';
import { StoreHeader } from '../../../components/layout/StoreHeader';
import { problemFromError } from '../../../lib/errors';
import {
  useCatalogFilters,
  useCategory,
  useCategories,
  useProducts,
} from '../hooks/useCatalog';
import { flattenCategoryTree } from '../model/categories';
import {
  PRODUCT_SORT_OPTIONS,
  PRODUCT_SORTS,
  type CatalogFiltersResponse,
  type CategoryTreeNode,
  type ProductSort,
} from '../model/types';

const PAGE_SIZE = 12;

interface FilterPanelProps {
  filters: CatalogFiltersResponse | undefined;
  categories: CategoryTreeNode[];
  showCategory: boolean;
  categoryValue: string;
  color: string;
  size: string;
  minPrice: string;
  maxPrice: string;
  activeFilterCount: number;
  onParamChange: (key: string, value: string | null) => void;
  onPriceChange: (min: string, max: string) => void;
  onClear: () => void;
}

function PriceFields({
  minPrice,
  maxPrice,
  onPriceChange,
}: {
  minPrice: string;
  maxPrice: string;
  onPriceChange: (min: string, max: string) => void;
}) {
  const [min, setMin] = useState(minPrice);
  const [max, setMax] = useState(maxPrice);

  const submit = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    onPriceChange(min.trim(), max.trim());
  };

  return (
    <form onSubmit={submit} className="flex flex-col gap-3">
      <fieldset className="flex flex-col gap-2">
        <legend className="text-sm font-medium text-ink">Price (LKR)</legend>
        <div className="grid grid-cols-2 gap-2">
          <div>
            <label htmlFor="filter-min-price" className="sr-only">
              Min price
            </label>
            <input
              id="filter-min-price"
              type="number"
              inputMode="decimal"
              min="0"
              step="0.01"
              value={min}
              onChange={(event) => setMin(event.target.value)}
              placeholder="Min"
              className="min-h-touch w-full rounded-soft border border-line bg-white px-3 text-sm text-ink placeholder:text-ink-subtle focus-visible:border-ink"
            />
          </div>
          <div>
            <label htmlFor="filter-max-price" className="sr-only">
              Max price
            </label>
            <input
              id="filter-max-price"
              type="number"
              inputMode="decimal"
              min="0"
              step="0.01"
              value={max}
              onChange={(event) => setMax(event.target.value)}
              placeholder="Max"
              className="min-h-touch w-full rounded-soft border border-line bg-white px-3 text-sm text-ink placeholder:text-ink-subtle focus-visible:border-ink"
            />
          </div>
        </div>
      </fieldset>
      <button
        type="submit"
        className="inline-flex min-h-touch items-center justify-center rounded-pill border border-line bg-white px-4 text-sm font-medium text-ink transition-colors hover:bg-offwhite"
      >
        Apply price
      </button>
    </form>
  );
}

function FilterPanel({
  filters,
  categories,
  showCategory,
  categoryValue,
  color,
  size,
  minPrice,
  maxPrice,
  activeFilterCount,
  onParamChange,
  onPriceChange,
  onClear,
}: FilterPanelProps) {
  const flatCategories = flattenCategoryTree(categories);

  return (
    <div className="flex flex-col gap-6">
      {showCategory ? (
        <div className="flex flex-col gap-1.5">
          <label
            htmlFor="filter-category"
            className="text-sm font-medium text-ink"
          >
            Category
          </label>
          <select
            id="filter-category"
            value={categoryValue}
            onChange={(event) =>
              onParamChange('category', event.target.value || null)
            }
            className="min-h-touch w-full rounded-soft border border-line bg-white px-3 text-sm text-ink focus-visible:border-ink"
          >
            <option value="">All categories</option>
            {flatCategories.map((category) => (
              <option key={category.id} value={category.slug}>
                {`${'— '.repeat(category.depth)}${category.name}`}
              </option>
            ))}
          </select>
        </div>
      ) : null}

      <fieldset className="flex flex-col gap-2">
        <legend className="text-sm font-medium text-ink">Colour</legend>
        <div className="flex flex-wrap gap-2">
          {filters?.colors.length ? (
            filters.colors.map((option) => {
              const selected = color === option.slug;
              return (
                <button
                  key={option.id}
                  type="button"
                  aria-pressed={selected}
                  onClick={() =>
                    onParamChange('color', selected ? null : option.slug)
                  }
                  className={`inline-flex min-h-touch items-center gap-2 rounded-pill border px-3 text-sm transition-colors ${
                    selected
                      ? 'border-ink bg-ink text-white'
                      : 'border-line bg-white text-ink hover:bg-offwhite'
                  }`}
                >
                  <span
                    aria-hidden="true"
                    className="size-4 rounded-full border border-ink/15"
                    style={{ backgroundColor: option.hexCode }}
                  />
                  {option.name}
                </button>
              );
            })
          ) : (
            <p className="text-sm text-ink-muted">No colour filters yet.</p>
          )}
        </div>
      </fieldset>

      <fieldset className="flex flex-col gap-2">
        <legend className="text-sm font-medium text-ink">Size</legend>
        <div className="flex flex-wrap gap-2">
          {filters?.sizes.length ? (
            filters.sizes.map((option) => {
              const selected = size === option.code;
              return (
                <button
                  key={option.id}
                  type="button"
                  aria-pressed={selected}
                  onClick={() =>
                    onParamChange('size', selected ? null : option.code)
                  }
                  title={option.label}
                  className={`inline-flex min-h-touch min-w-touch items-center justify-center rounded-pill border px-3 text-sm transition-colors ${
                    selected
                      ? 'border-ink bg-ink text-white'
                      : 'border-line bg-white text-ink hover:bg-offwhite'
                  }`}
                >
                  {option.label}
                </button>
              );
            })
          ) : (
            <p className="text-sm text-ink-muted">No size filters yet.</p>
          )}
        </div>
      </fieldset>

      <PriceFields
        key={`${minPrice}|${maxPrice}`}
        minPrice={minPrice}
        maxPrice={maxPrice}
        onPriceChange={onPriceChange}
      />

      <button
        type="button"
        onClick={onClear}
        disabled={activeFilterCount === 0}
        className="inline-flex min-h-touch items-center justify-center rounded-pill border border-line bg-white px-4 text-sm font-medium text-ink transition-colors hover:bg-offwhite disabled:opacity-50"
      >
        Clear filters
      </button>
    </div>
  );
}

interface CatalogListingPageProps {
  categorySlug?: string;
}

function firstParam(params: URLSearchParams, key: string): string {
  return params.get(key) ?? '';
}

export function CatalogListingPage({ categorySlug }: CatalogListingPageProps) {
  const [searchParams, setSearchParams] = useSearchParams();
  const [filtersOpen, setFiltersOpen] = useState(false);

  const q = firstParam(searchParams, 'q');
  const color = firstParam(searchParams, 'color');
  const size = firstParam(searchParams, 'size');
  const minPrice = firstParam(searchParams, 'minPrice');
  const maxPrice = firstParam(searchParams, 'maxPrice');
  const sortRaw = searchParams.get('sort');
  const sort: ProductSort = PRODUCT_SORTS.includes(sortRaw as ProductSort)
    ? (sortRaw as ProductSort)
    : 'newest';
  const page = Math.max(
    1,
    Number.parseInt(searchParams.get('page') ?? '1', 10) || 1,
  );
  const categoryParam = categorySlug
    ? ''
    : firstParam(searchParams, 'category');
  const effectiveCategory = categorySlug ?? (categoryParam || undefined);

  const categories = useCategories();
  const filters = useCatalogFilters();
  const categoryDetail = useCategory(effectiveCategory);
  const products = useProducts({
    category: effectiveCategory,
    q: q || undefined,
    color: color || undefined,
    size: size || undefined,
    minPrice: minPrice || undefined,
    maxPrice: maxPrice || undefined,
    sort,
    page,
    pageSize: PAGE_SIZE,
  });

  useEffect(() => {
    if (!filtersOpen) {
      return;
    }
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape') {
        setFiltersOpen(false);
      }
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [filtersOpen]);

  const updateParam = (key: string, value: string | null) => {
    const next = new URLSearchParams(searchParams);
    if (value) {
      next.set(key, value);
    } else {
      next.delete(key);
    }
    next.delete('page');
    setSearchParams(next);
  };

  const updatePrice = (min: string, max: string) => {
    const next = new URLSearchParams(searchParams);
    if (min) next.set('minPrice', min);
    else next.delete('minPrice');
    if (max) next.set('maxPrice', max);
    else next.delete('maxPrice');
    next.delete('page');
    setSearchParams(next);
  };

  const clearFilters = () => {
    const next = new URLSearchParams(searchParams);
    for (const key of [
      'q',
      'color',
      'size',
      'minPrice',
      'maxPrice',
      'sort',
      'page',
    ]) {
      next.delete(key);
    }
    if (!categorySlug) {
      next.delete('category');
    }
    setSearchParams(next);
  };

  const changePage = (nextPage: number) => {
    const next = new URLSearchParams(searchParams);
    if (nextPage <= 1) next.delete('page');
    else next.set('page', String(nextPage));
    setSearchParams(next);
  };

  const activeFilterCount =
    [q, color, size, minPrice, maxPrice, categoryParam].filter(Boolean).length +
    (sort !== 'newest' ? 1 : 0);

  const categoryProblem = problemFromError(categoryDetail.error);
  const categoryNotFound =
    Boolean(categorySlug) &&
    categoryProblem !== null &&
    categoryProblem.status === 404;

  const listingProblem = problemFromError(products.error);
  const listingNotFound =
    listingProblem !== null &&
    listingProblem.status === 404 &&
    !categoryNotFound;

  const categoryData = categoryDetail.data;
  const heading = categoryData
    ? categoryData.name
    : q
      ? `Search results for “${q}”`
      : 'Shop all pieces';

  return (
    <div className="flex min-h-dvh flex-col bg-offwhite text-ink">
      <a
        href="#store-main"
        className="sr-only rounded-soft bg-ink px-4 py-2 text-white focus:not-sr-only focus:absolute focus:top-3 focus:left-3 focus:z-50"
      >
        Skip to content
      </a>
      <StoreHeader />

      <main
        id="store-main"
        className="mx-auto flex w-full max-w-6xl flex-1 flex-col gap-6 px-5 py-8 sm:px-8 sm:py-10"
      >
        <div>
          {categoryData ? (
            <nav aria-label="Breadcrumb" className="mb-3">
              <ol className="flex flex-wrap items-center gap-1 text-sm text-ink-muted">
                <li>
                  <Link
                    to="/"
                    className="inline-flex min-h-touch items-center rounded-pill pr-1 hover:text-ink"
                  >
                    Home
                  </Link>
                </li>
                {categoryData.breadcrumb.map((crumb, index) => {
                  const last = index === categoryData.breadcrumb.length - 1;
                  return (
                    <li key={crumb.id} className="flex items-center gap-1">
                      <span aria-hidden="true">/</span>
                      {last ? (
                        <span aria-current="page" className="px-1 text-ink">
                          {crumb.name}
                        </span>
                      ) : (
                        <Link
                          to={`/category/${crumb.slug}`}
                          className="inline-flex min-h-touch items-center rounded-pill px-1 hover:text-ink"
                        >
                          {crumb.name}
                        </Link>
                      )}
                    </li>
                  );
                })}
              </ol>
            </nav>
          ) : null}

          <p className="text-xs font-medium tracking-[0.16em] text-ink-muted uppercase">
            {categoryData ? 'Department' : 'Catalogue'}
          </p>
          <h1 className="mt-1 font-display text-4xl font-medium tracking-tight sm:text-5xl">
            {heading}
          </h1>
          {categoryData?.description ? (
            <p className="mt-2 max-w-2xl text-sm leading-relaxed text-ink-muted sm:text-base">
              {categoryData.description}
            </p>
          ) : null}

          {q ? (
            <div className="mt-3 flex flex-wrap items-center gap-2 text-sm">
              <span className="text-ink-muted">Search term:</span>
              <span className="rounded-pill bg-white px-3 py-1 ring-1 ring-line">
                “{q}”
              </span>
              <button
                type="button"
                onClick={() => updateParam('q', null)}
                className="inline-flex min-h-touch items-center rounded-pill px-3 text-sm font-medium text-ink underline decoration-line underline-offset-4 hover:decoration-ink"
              >
                Clear search
              </button>
            </div>
          ) : null}

          {categoryData && categoryData.children.length > 0 ? (
            <ul
              aria-label="Subcategories"
              className="mt-4 flex flex-wrap gap-2"
            >
              {categoryData.children.map((child) => (
                <li key={child.id}>
                  <Link
                    to={`/category/${child.slug}`}
                    className="inline-flex min-h-touch items-center rounded-pill border border-line bg-white px-4 text-sm font-medium text-ink transition-colors hover:bg-offwhite"
                  >
                    {child.name}
                  </Link>
                </li>
              ))}
            </ul>
          ) : null}
        </div>

        {categoryNotFound ? (
          <EmptyState
            title="We couldn’t find that department"
            action={
              <Link
                to="/shop"
                className="inline-flex min-h-touch items-center rounded-pill border border-ink bg-ink px-5 text-sm font-medium text-white"
              >
                Browse all pieces
              </Link>
            }
          >
            It may have been renamed or is no longer available.
          </EmptyState>
        ) : (
          <div className="grid gap-6 md:grid-cols-[minmax(0,240px)_minmax(0,1fr)]">
            <div className="hidden md:block">
              <aside
                aria-label="Filters"
                className="rounded-soft border border-line bg-white/85 p-4 shadow-sm"
              >
                <FilterPanel
                  filters={filters.data}
                  categories={categories.data ?? []}
                  showCategory={!categorySlug}
                  categoryValue={categoryParam}
                  color={color}
                  size={size}
                  minPrice={minPrice}
                  maxPrice={maxPrice}
                  activeFilterCount={activeFilterCount}
                  onParamChange={updateParam}
                  onPriceChange={updatePrice}
                  onClear={clearFilters}
                />
              </aside>
            </div>

            <div className="flex flex-col gap-5">
              <div className="flex flex-wrap items-center justify-between gap-3">
                <div className="flex items-center gap-3">
                  <button
                    type="button"
                    onClick={() => setFiltersOpen(true)}
                    aria-haspopup="dialog"
                    className="inline-flex min-h-touch items-center rounded-pill border border-ink bg-ink px-5 text-sm font-medium text-white md:hidden"
                  >
                    {activeFilterCount > 0
                      ? `Filters (${activeFilterCount})`
                      : 'Filters'}
                  </button>
                  {products.data ? (
                    <p className="text-sm text-ink-muted">
                      {products.data.totalItems}{' '}
                      {products.data.totalItems === 1 ? 'piece' : 'pieces'}
                    </p>
                  ) : null}
                </div>

                <div className="flex items-center gap-2">
                  <label
                    htmlFor="catalog-sort"
                    className="text-sm font-medium text-ink"
                  >
                    Sort by
                  </label>
                  <select
                    id="catalog-sort"
                    value={sort}
                    onChange={(event) =>
                      updateParam(
                        'sort',
                        event.target.value === 'newest'
                          ? null
                          : event.target.value,
                      )
                    }
                    className="min-h-touch rounded-soft border border-line bg-white px-3 text-sm text-ink focus-visible:border-ink"
                  >
                    {PRODUCT_SORT_OPTIONS.map((option) => (
                      <option key={option.value} value={option.value}>
                        {option.label}
                      </option>
                    ))}
                  </select>
                </div>
              </div>

              <section aria-label="Products" aria-busy={products.isPending}>
                {products.isPending ? (
                  <div role="status" aria-live="polite">
                    <span className="sr-only">Loading pieces…</span>
                    <ProductGridSkeleton count={6} />
                  </div>
                ) : listingNotFound ? (
                  <EmptyState
                    title="We couldn’t find those filters"
                    action={
                      <button
                        type="button"
                        onClick={clearFilters}
                        className="inline-flex min-h-touch items-center rounded-pill border border-ink bg-ink px-5 text-sm font-medium text-white"
                      >
                        Clear filters
                      </button>
                    }
                  >
                    A selected category, colour or size is no longer available.
                  </EmptyState>
                ) : products.isError ? (
                  <ErrorState
                    title="We couldn’t load pieces just now."
                    onRetry={() => void products.refetch()}
                    retrying={products.isFetching}
                  />
                ) : products.data.items.length === 0 ? (
                  <EmptyState
                    title="No pieces match these filters"
                    action={
                      activeFilterCount > 0 ? (
                        <button
                          type="button"
                          onClick={clearFilters}
                          className="inline-flex min-h-touch items-center rounded-pill border border-ink bg-ink px-5 text-sm font-medium text-white"
                        >
                          Clear filters
                        </button>
                      ) : (
                        <Link
                          to="/shop"
                          className="inline-flex min-h-touch items-center rounded-pill border border-ink bg-ink px-5 text-sm font-medium text-white"
                        >
                          Browse all pieces
                        </Link>
                      )
                    }
                  >
                    Try removing a filter or exploring another department.
                  </EmptyState>
                ) : (
                  <div className="grid grid-cols-2 gap-4 sm:gap-5 lg:grid-cols-3">
                    {products.data.items.map((product) => (
                      <ProductCard key={product.id} product={product} />
                    ))}
                  </div>
                )}
              </section>

              {products.data && !products.isError && !listingNotFound ? (
                <Pagination
                  page={products.data.page}
                  totalPages={products.data.totalPages}
                  onPageChange={changePage}
                />
              ) : null}
            </div>
          </div>
        )}
      </main>

      {filtersOpen ? (
        <div className="fixed inset-0 z-40 flex flex-col justify-end bg-ink/40 md:hidden">
          <div
            role="dialog"
            aria-modal="true"
            aria-label="Filters"
            className="max-h-[85dvh] overflow-y-auto rounded-t-soft bg-offwhite p-5 shadow-xl"
          >
            <div className="mb-4 flex items-center justify-between gap-3">
              <h2 className="font-display text-2xl font-medium">Filters</h2>
              <button
                type="button"
                onClick={() => setFiltersOpen(false)}
                className="inline-flex min-h-touch items-center rounded-pill border border-line bg-white px-4 text-sm font-medium text-ink"
              >
                Close filters
              </button>
            </div>
            <FilterPanel
              filters={filters.data}
              categories={categories.data ?? []}
              showCategory={!categorySlug}
              categoryValue={categoryParam}
              color={color}
              size={size}
              minPrice={minPrice}
              maxPrice={maxPrice}
              activeFilterCount={activeFilterCount}
              onParamChange={updateParam}
              onPriceChange={(min, max) => {
                updatePrice(min, max);
                setFiltersOpen(false);
              }}
              onClear={() => {
                clearFilters();
                setFiltersOpen(false);
              }}
            />
            <button
              type="button"
              onClick={() => setFiltersOpen(false)}
              className="mt-4 inline-flex min-h-touch w-full items-center justify-center rounded-pill border border-ink bg-ink px-5 text-sm font-medium text-white"
            >
              Show results
            </button>
          </div>
        </div>
      ) : null}

      <StoreFooter />
    </div>
  );
}

export function ShopPage() {
  return <CatalogListingPage />;
}

export function CategoryPage() {
  const { slug } = useParams<{ slug: string }>();
  return <CatalogListingPage categorySlug={slug} />;
}

export default CatalogListingPage;

import { useState, type FormEvent } from 'react';
import { Link } from 'react-router-dom';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { Alert } from '../../../components/ui/Alert';
import { Pagination } from '../../../components/common/Pagination';
import { Price } from '../../../components/common/Price';
import {
  EmptyState,
  ErrorState,
  ProductGridSkeleton,
} from '../../../components/common/States';
import { formatDateTime } from '../../../lib/formatters';
import {
  fieldErrorMap,
  messageForProblem,
  problemFromError,
} from '../../../lib/errors';
import {
  AdminInputField,
  AdminSelectField,
  adminButtonPrimary,
  adminButtonSecondary,
} from '../components/AdminFields';
import { deleteAdminProduct } from '../api/adminCatalog';
import {
  invalidateCatalogQueries,
  useAdminCategories,
  useAdminProducts,
} from '../hooks/useAdminCatalog';
import type { AdminCategoryNode } from '../model/types';

function flattenCategories(
  nodes: AdminCategoryNode[],
  depth = 0,
): { id: number; name: string; depth: number }[] {
  const rows: { id: number; name: string; depth: number }[] = [];
  for (const node of nodes) {
    rows.push({ id: node.id, name: node.name, depth });
    rows.push(...flattenCategories(node.children, depth + 1));
  }
  return rows;
}

const statusClasses: Record<string, string> = {
  DRAFT: 'bg-butter/70 text-ink',
  ACTIVE: 'bg-sage/70 text-ink',
  ARCHIVED: 'bg-line text-ink-muted',
};

export function AdminProductsPage() {
  const queryClient = useQueryClient();
  const [queryInput, setQueryInput] = useState('');
  const [q, setQ] = useState('');
  const [status, setStatus] = useState('');
  const [categoryId, setCategoryId] = useState('');
  const [page, setPage] = useState(1);
  const [deleteError, setDeleteError] = useState<string | null>(null);

  const categories = useAdminCategories();
  const products = useAdminProducts({
    q: q || undefined,
    status: status || undefined,
    categoryId: categoryId || undefined,
    page,
    pageSize: 10,
  });

  const remove = useMutation({
    mutationFn: (id: number) => deleteAdminProduct(id),
    onSuccess: () => {
      setDeleteError(null);
      invalidateCatalogQueries(queryClient);
    },
    onError: (error) => {
      const problem = problemFromError(error);
      setDeleteError(messageForProblem(problem));
      const fieldErrors = fieldErrorMap(problem);
      if (Object.keys(fieldErrors).length > 0) {
        setDeleteError(
          Object.values(fieldErrors).join(' ') || messageForProblem(problem),
        );
      }
    },
  });

  const applySearch = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    setQ(queryInput.trim());
    setPage(1);
  };

  const clearFilters = () => {
    setQueryInput('');
    setQ('');
    setStatus('');
    setCategoryId('');
    setPage(1);
  };

  const categoryRows = flattenCategories(categories.data ?? []);

  return (
    <div className="flex flex-col gap-6">
      <div className="flex flex-wrap items-end justify-between gap-3">
        <div>
          <p className="text-xs font-medium tracking-[0.16em] text-ink-muted uppercase">
            Catalogue
          </p>
          <h1 className="mt-2 font-display text-3xl font-medium tracking-tight sm:text-4xl">
            Products
          </h1>
          <p className="mt-2 text-sm text-ink-muted">
            Draft, complete and publish products. Only drafts without stock
            movements can be deleted.
          </p>
        </div>
        <Link to="/admin/products/new" className={adminButtonPrimary}>
          New product
        </Link>
      </div>

      <form
        onSubmit={applySearch}
        className="flex flex-col gap-3 rounded-soft border border-line bg-white/85 p-4 shadow-sm sm:flex-row sm:items-end"
        aria-label="Product filters"
      >
        <div className="flex-1">
          <AdminInputField
            id="admin-products-search"
            label="Search products"
            value={queryInput}
            onChange={(event) => setQueryInput(event.target.value)}
            placeholder="Name or slug"
          />
        </div>
        <div className="min-w-40">
          <AdminSelectField
            id="admin-products-status"
            label="Status"
            value={status}
            onChange={(event) => {
              setStatus(event.target.value);
              setPage(1);
            }}
          >
            <option value="">All statuses</option>
            <option value="DRAFT">Draft</option>
            <option value="ACTIVE">Active</option>
            <option value="ARCHIVED">Archived</option>
          </AdminSelectField>
        </div>
        <div className="min-w-44">
          <AdminSelectField
            id="admin-products-category"
            label="Category"
            value={categoryId}
            onChange={(event) => {
              setCategoryId(event.target.value);
              setPage(1);
            }}
          >
            <option value="">All categories</option>
            {categoryRows.map((category) => (
              <option key={category.id} value={category.id}>
                {`${'— '.repeat(category.depth)}${category.name}`}
              </option>
            ))}
          </AdminSelectField>
        </div>
        <div className="flex flex-wrap gap-2">
          <button type="submit" className={adminButtonPrimary}>
            Apply
          </button>
          <button
            type="button"
            onClick={clearFilters}
            className={adminButtonSecondary}
          >
            Clear
          </button>
        </div>
      </form>

      {deleteError ? <Alert tone="error">{deleteError}</Alert> : null}

      {products.isPending ? (
        <div role="status" aria-live="polite">
          <span className="sr-only">Loading products…</span>
          <ProductGridSkeleton count={4} />
        </div>
      ) : products.isError ? (
        <ErrorState
          title="We couldn’t load products."
          onRetry={() => void products.refetch()}
          retrying={products.isFetching}
        />
      ) : products.data.items.length === 0 ? (
        <EmptyState
          title="No products match these filters"
          action={
            <Link to="/admin/products/new" className={adminButtonPrimary}>
              Create a product
            </Link>
          }
        >
          Try clearing filters or start a new draft.
        </EmptyState>
      ) : (
        <div className="overflow-x-auto rounded-soft border border-line bg-white/85 shadow-sm">
          <table className="w-full min-w-[720px] text-left text-sm">
            <thead className="border-b border-line bg-offwhite/70 text-xs tracking-[0.12em] text-ink-muted uppercase">
              <tr>
                <th scope="col" className="px-4 py-3">
                  Product
                </th>
                <th scope="col" className="px-4 py-3">
                  Category
                </th>
                <th scope="col" className="px-4 py-3">
                  Status
                </th>
                <th scope="col" className="px-4 py-3">
                  Price from
                </th>
                <th scope="col" className="px-4 py-3">
                  Variants
                </th>
                <th scope="col" className="px-4 py-3">
                  Updated
                </th>
                <th scope="col" className="px-4 py-3">
                  Actions
                </th>
              </tr>
            </thead>
            <tbody className="divide-y divide-line">
              {products.data.items.map((product) => (
                <tr key={product.id}>
                  <td className="px-4 py-3">
                    <p className="font-medium text-ink">{product.name}</p>
                    <p className="text-xs text-ink-muted">/{product.slug}</p>
                  </td>
                  <td className="px-4 py-3 text-ink-muted">
                    {product.categoryName ?? '—'}
                  </td>
                  <td className="px-4 py-3">
                    <span
                      className={`inline-flex rounded-pill px-2.5 py-1 text-xs font-medium ${
                        statusClasses[product.status] ?? 'bg-line text-ink'
                      }`}
                    >
                      {product.status}
                    </span>
                  </td>
                  <td className="px-4 py-3">
                    <Price
                      amount={product.priceFrom}
                      currency={product.currency}
                    />
                  </td>
                  <td className="px-4 py-3 text-ink-muted">
                    {product.variantCount}
                  </td>
                  <td className="px-4 py-3 text-xs text-ink-muted">
                    {formatDateTime(product.updatedAt)}
                  </td>
                  <td className="px-4 py-3">
                    <div className="flex flex-wrap items-center gap-2">
                      <Link
                        to={`/admin/products/${product.id}/edit`}
                        className={adminButtonSecondary}
                        aria-label={`Edit ${product.name}`}
                      >
                        Edit
                      </Link>
                      {product.status === 'DRAFT' ? (
                        <button
                          type="button"
                          onClick={() => remove.mutate(product.id)}
                          disabled={remove.isPending}
                          aria-label={`Delete draft ${product.name}`}
                          className={adminButtonSecondary}
                        >
                          Delete
                        </button>
                      ) : null}
                    </div>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}

      {products.data ? (
        <Pagination
          page={products.data.page}
          totalPages={products.data.totalPages}
          onPageChange={setPage}
        />
      ) : null}
    </div>
  );
}

export default AdminProductsPage;

import { useState, type ChangeEvent, type FormEvent } from 'react';
import { Link, useNavigate, useParams } from 'react-router-dom';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { Alert } from '../../../components/ui/Alert';
import { EmptyState, ErrorState } from '../../../components/common/States';
import { Price } from '../../../components/common/Price';
import {
  fieldErrorMap,
  messageForProblem,
  problemFromError,
} from '../../../lib/errors';
import {
  AdminCheckboxField,
  AdminInputField,
  AdminSelectField,
  AdminTextAreaField,
  adminButtonDanger,
  adminButtonPrimary,
  adminButtonSecondary,
} from '../components/AdminFields';
import {
  attachAdminProductColor,
  createAdminProduct,
  createAdminVariant,
  deleteAdminProduct,
  deleteAdminProductColor,
  deleteAdminProductImage,
  deleteAdminVariant,
  updateAdminProduct,
  updateAdminProductColor,
  updateAdminProductImage,
  updateAdminVariant,
  uploadAdminProductImage,
} from '../api/adminCatalog';
import {
  invalidateCatalogQueries,
  useAdminCategories,
  useAdminColors,
  useAdminProduct,
  useAdminSizes,
} from '../hooks/useAdminCatalog';
import type {
  AdminCategoryNode,
  AdminImageResponse,
  AdminProductColorResponse,
  AdminProductDetailResponse,
  AdminVariantResponse,
  ProductStatus,
  ProductUpdateInput,
} from '../model/types';

function flattenCategoryOptions(
  nodes: AdminCategoryNode[],
  depth = 0,
): { id: number; name: string; depth: number }[] {
  const rows: { id: number; name: string; depth: number }[] = [];
  for (const node of nodes) {
    rows.push({ id: node.id, name: node.name, depth });
    rows.push(...flattenCategoryOptions(node.children, depth + 1));
  }
  return rows;
}

function parseNonNegativeInt(raw: string, fallback = 0): number {
  const parsed = Number.parseInt(raw, 10);
  if (!Number.isFinite(parsed) || parsed < 0) {
    return fallback;
  }
  return parsed;
}

function StaleBanner({
  stale,
  onReload,
  reloading,
}: {
  stale: boolean;
  onReload: () => void;
  reloading: boolean;
}) {
  if (!stale) {
    return null;
  }
  return (
    <div className="flex flex-col gap-3 rounded-soft border border-blush bg-blush/40 px-4 py-3 text-sm text-ink sm:flex-row sm:items-center sm:justify-between">
      <p>
        This product was changed elsewhere since you opened it. Reload the
        latest version before saving again.
      </p>
      <button
        type="button"
        onClick={onReload}
        disabled={reloading}
        className={adminButtonPrimary}
      >
        {reloading ? 'Reloading…' : 'Reload latest'}
      </button>
    </div>
  );
}

function useStaleAwareError(onStale: () => void) {
  return (error: unknown): string | null => {
    const problem = problemFromError(error);
    if (problem?.code === 'STALE_RESOURCE') {
      onStale();
      return null;
    }
    return messageForProblem(problem);
  };
}

export function AdminProductEditorPage() {
  const { id } = useParams<{ id: string }>();
  if (id === undefined) {
    return <NewProductForm />;
  }
  const productId = Number(id);
  if (!Number.isFinite(productId) || productId <= 0) {
    return (
      <EmptyState title="Product not found">
        The product link is not valid. Return to the product list.
      </EmptyState>
    );
  }
  return <EditProduct productId={productId} />;
}

function NewProductForm() {
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const categories = useAdminCategories();
  const [form, setForm] = useState({
    name: '',
    slug: '',
    categoryId: '',
    shortDescription: '',
    description: '',
    basePrice: '',
    currency: 'LKR',
    isFeatured: false,
  });
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [formError, setFormError] = useState<string | null>(null);

  const create = useMutation({
    mutationFn: () => {
      const clientErrors: Record<string, string> = {};
      if (!form.name.trim()) clientErrors['name'] = 'Name is required.';
      if (!form.slug.trim()) clientErrors['slug'] = 'Slug is required.';
      if (!form.categoryId) clientErrors['categoryId'] = 'Choose a category.';
      if (!form.description.trim())
        clientErrors['description'] = 'Description is required.';
      const price = Number(form.basePrice);
      if (
        form.basePrice.trim() === '' ||
        !Number.isFinite(price) ||
        price < 0
      ) {
        clientErrors['basePrice'] = 'Enter a valid price of 0 or more.';
      }
      if (!form.currency.trim())
        clientErrors['currency'] = 'Currency is required.';
      if (Object.keys(clientErrors).length > 0) {
        setErrors(clientErrors);
        return Promise.reject(new Error('client-validation'));
      }
      setErrors({});
      return createAdminProduct({
        name: form.name.trim(),
        slug: form.slug.trim(),
        categoryId: Number(form.categoryId),
        shortDescription: form.shortDescription.trim() || null,
        description: form.description.trim(),
        basePrice: price,
        currency: form.currency.trim().toUpperCase(),
        isFeatured: form.isFeatured,
      });
    },
    onSuccess: (created) => {
      invalidateCatalogQueries(queryClient);
      navigate(`/admin/products/${created.id}/edit`, { replace: true });
    },
    onError: (error) => {
      if (error instanceof Error && error.message === 'client-validation') {
        setFormError(null);
        return;
      }
      const problem = problemFromError(error);
      const fields = fieldErrorMap(problem);
      setErrors(fields);
      setFormError(
        Object.keys(fields).length > 0 ? null : messageForProblem(problem),
      );
    },
  });

  const categoryRows = flattenCategoryOptions(categories.data ?? []);

  const onSubmit = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    setFormError(null);
    create.mutate();
  };

  return (
    <div className="flex flex-col gap-6">
      <div>
        <nav aria-label="Breadcrumb" className="text-sm text-ink-muted">
          <Link to="/admin/products" className="underline underline-offset-4">
            Products
          </Link>
          <span aria-hidden="true"> / </span>
          <span>New product</span>
        </nav>
        <h1 className="mt-2 font-display text-3xl font-medium tracking-tight sm:text-4xl">
          New product
        </h1>
        <p className="mt-2 max-w-2xl text-sm text-ink-muted">
          Start with the product details. It is saved as a draft so you can add
          colours, variants and images before publishing.
        </p>
      </div>

      <form
        onSubmit={onSubmit}
        noValidate
        aria-label="New product"
        className="flex flex-col gap-4 rounded-soft border border-line bg-white/85 p-5 shadow-sm sm:p-6"
      >
        {formError ? <Alert tone="error">{formError}</Alert> : null}
        <div className="grid gap-4 sm:grid-cols-2">
          <AdminInputField
            id="new-product-name"
            label="Name"
            value={form.name}
            onChange={(event) =>
              setForm((current) => ({ ...current, name: event.target.value }))
            }
            error={errors['name']}
          />
          <AdminInputField
            id="new-product-slug"
            label="Slug"
            value={form.slug}
            onChange={(event) =>
              setForm((current) => ({ ...current, slug: event.target.value }))
            }
            error={errors['slug']}
            hint="Lowercase letters, digits and single hyphens."
          />
          <AdminSelectField
            id="new-product-category"
            label="Category"
            value={form.categoryId}
            onChange={(event) =>
              setForm((current) => ({
                ...current,
                categoryId: event.target.value,
              }))
            }
            error={errors['categoryId']}
          >
            <option value="">Choose a category</option>
            {categoryRows.map((category) => (
              <option key={category.id} value={category.id}>
                {`${'— '.repeat(category.depth)}${category.name}`}
              </option>
            ))}
          </AdminSelectField>
          <div className="grid grid-cols-[1fr_100px] gap-2">
            <AdminInputField
              id="new-product-price"
              label="Base price"
              type="number"
              inputMode="decimal"
              min="0"
              step="0.01"
              value={form.basePrice}
              onChange={(event) =>
                setForm((current) => ({
                  ...current,
                  basePrice: event.target.value,
                }))
              }
              error={errors['basePrice']}
            />
            <AdminInputField
              id="new-product-currency"
              label="Currency"
              value={form.currency}
              onChange={(event) =>
                setForm((current) => ({
                  ...current,
                  currency: event.target.value,
                }))
              }
              error={errors['currency']}
            />
          </div>
        </div>
        <AdminInputField
          id="new-product-short-description"
          label="Short description"
          value={form.shortDescription}
          onChange={(event) =>
            setForm((current) => ({
              ...current,
              shortDescription: event.target.value,
            }))
          }
          error={errors['shortDescription']}
        />
        <AdminTextAreaField
          id="new-product-description"
          label="Description"
          value={form.description}
          onChange={(event) =>
            setForm((current) => ({
              ...current,
              description: event.target.value,
            }))
          }
          error={errors['description']}
        />
        <AdminCheckboxField
          id="new-product-featured"
          label="Featured on the home page"
          checked={form.isFeatured}
          onChange={(event) =>
            setForm((current) => ({
              ...current,
              isFeatured: event.target.checked,
            }))
          }
        />
        <div className="flex flex-wrap items-center gap-2">
          <button
            type="submit"
            disabled={create.isPending}
            className={adminButtonPrimary}
          >
            {create.isPending ? 'Creating draft…' : 'Create draft'}
          </button>
          <Link to="/admin/products" className={adminButtonSecondary}>
            Cancel
          </Link>
        </div>
      </form>
    </div>
  );
}

function statusBadgeClass(status: ProductStatus): string {
  if (status === 'ACTIVE') return 'bg-sage/70 text-ink';
  if (status === 'ARCHIVED') return 'bg-line text-ink-muted';
  return 'bg-butter/70 text-ink';
}

function EditProduct({ productId }: { productId: number }) {
  const product = useAdminProduct(productId);
  const categories = useAdminCategories();
  const colors = useAdminColors();
  const sizes = useAdminSizes();
  const [stale, setStale] = useState(false);

  if (product.isPending) {
    return (
      <p role="status" className="text-sm text-ink-muted">
        Loading product…
      </p>
    );
  }

  if (product.isError || !product.data) {
    const problem = problemFromError(product.error);
    if (problem?.status === 404) {
      return (
        <EmptyState
          title="Product not found"
          action={
            <Link to="/admin/products" className={adminButtonPrimary}>
              Back to products
            </Link>
          }
        >
          It may have been deleted.
        </EmptyState>
      );
    }
    return (
      <ErrorState
        title="We couldn’t load this product."
        onRetry={() => void product.refetch()}
        retrying={product.isFetching}
      />
    );
  }

  const data = product.data;

  return (
    <div className="flex flex-col gap-6">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <nav aria-label="Breadcrumb" className="text-sm text-ink-muted">
            <Link to="/admin/products" className="underline underline-offset-4">
              Products
            </Link>
            <span aria-hidden="true"> / </span>
            <span>{data.name}</span>
          </nav>
          <div className="mt-2 flex flex-wrap items-center gap-3">
            <h1 className="font-display text-3xl font-medium tracking-tight sm:text-4xl">
              {data.name}
            </h1>
            <span
              className={`inline-flex rounded-pill px-2.5 py-1 text-xs font-medium ${statusBadgeClass(data.status)}`}
            >
              {data.status}
            </span>
          </div>
          <p className="mt-1 text-sm text-ink-muted">
            /{data.slug} · {data.categoryName} · version {data.version}
          </p>
        </div>
        {data.status === 'ACTIVE' ? (
          <Link to={`/product/${data.slug}`} className={adminButtonSecondary}>
            View in storefront
          </Link>
        ) : null}
      </div>

      <StaleBanner
        stale={stale}
        onReload={() => {
          setStale(false);
          void product.refetch();
        }}
        reloading={product.isFetching}
      />

      <ProductDetailsSection
        key={`details-${data.id}-${data.version}`}
        product={data}
        categories={categories.data ?? []}
        onStale={() => setStale(true)}
      />
      <ProductColorsSection
        product={data}
        allColors={colors.data ?? []}
        onStale={() => setStale(true)}
      />
      <ProductVariantsSection
        product={data}
        sizes={sizes.data ?? []}
        onStale={() => setStale(true)}
      />
      <ProductImagesSection product={data} onStale={() => setStale(true)} />
      <DeleteDraftSection product={data} />
    </div>
  );
}

function ProductDetailsSection({
  product,
  categories,
  onStale,
}: {
  product: AdminProductDetailResponse;
  categories: AdminCategoryNode[];
  onStale: () => void;
}) {
  const queryClient = useQueryClient();
  const handleError = useStaleAwareError(onStale);
  const [form, setForm] = useState({
    name: product.name,
    slug: product.slug,
    categoryId: String(product.categoryId),
    shortDescription: product.shortDescription ?? '',
    description: product.description,
    basePrice: product.basePrice,
    currency: product.currency,
    isFeatured: product.isFeatured,
    status: product.status,
  });
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [formError, setFormError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  const activeVariants = product.variants.filter(
    (variant) => variant.isActive,
  ).length;
  const hasPrimary = product.images.some((image) => image.isPrimary);
  const missingPreconditions: string[] = [];
  if (activeVariants === 0) missingPreconditions.push('an active variant');
  if (!hasPrimary) missingPreconditions.push('a primary image');
  const canPublish = missingPreconditions.length === 0;

  const save = useMutation({
    mutationFn: (targetStatus: ProductStatus) => {
      const price = Number(form.basePrice);
      const payload: ProductUpdateInput = {
        name: form.name.trim(),
        slug: form.slug.trim(),
        categoryId: Number(form.categoryId),
        shortDescription: form.shortDescription.trim() || null,
        description: form.description.trim(),
        basePrice: Number.isFinite(price) ? price : 0,
        currency: form.currency.trim().toUpperCase(),
        isFeatured: form.isFeatured,
        status: targetStatus,
        version: product.version,
      };
      return updateAdminProduct(product.id, payload);
    },
    onSuccess: (saved) => {
      setErrors({});
      setFormError(null);
      setNotice(
        saved.status === 'ACTIVE' && product.status !== 'ACTIVE'
          ? 'Product published.'
          : 'Product details saved.',
      );
      invalidateCatalogQueries(queryClient);
    },
    onError: (error) => {
      setNotice(null);
      const problem = problemFromError(error);
      const fields = fieldErrorMap(problem);
      setErrors(fields);
      if (problem?.code === 'STALE_RESOURCE') {
        handleError(error);
        setFormError(null);
        return;
      }
      setFormError(
        Object.keys(fields).length > 0
          ? null
          : (handleError(error) ?? messageForProblem(problem)),
      );
    },
  });

  const onSubmit = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    setNotice(null);
    setFormError(null);
    setErrors({});
    save.mutate(form.status);
  };

  const categoryRows = flattenCategoryOptions(categories);

  return (
    <section
      aria-labelledby="product-details-heading"
      className="flex flex-col gap-4 rounded-soft border border-line bg-white/85 p-5 shadow-sm sm:p-6"
    >
      <h2
        id="product-details-heading"
        className="font-display text-2xl font-medium tracking-tight"
      >
        Details
      </h2>

      {formError ? <Alert tone="error">{formError}</Alert> : null}
      {notice ? <Alert tone="success">{notice}</Alert> : null}

      <form onSubmit={onSubmit} noValidate className="flex flex-col gap-4">
        <div className="grid gap-4 sm:grid-cols-2">
          <AdminInputField
            id="product-name"
            label="Name"
            value={form.name}
            onChange={(event) =>
              setForm((current) => ({ ...current, name: event.target.value }))
            }
            error={errors['name']}
          />
          <AdminInputField
            id="product-slug"
            label="Slug"
            value={form.slug}
            onChange={(event) =>
              setForm((current) => ({ ...current, slug: event.target.value }))
            }
            error={errors['slug']}
          />
          <AdminSelectField
            id="product-category"
            label="Category"
            value={form.categoryId}
            onChange={(event) =>
              setForm((current) => ({
                ...current,
                categoryId: event.target.value,
              }))
            }
            error={errors['categoryId']}
          >
            {categoryRows.map((category) => (
              <option key={category.id} value={category.id}>
                {`${'— '.repeat(category.depth)}${category.name}`}
              </option>
            ))}
          </AdminSelectField>
          <div className="grid grid-cols-[1fr_100px] gap-2">
            <AdminInputField
              id="product-price"
              label="Base price"
              type="number"
              inputMode="decimal"
              min="0"
              step="0.01"
              value={form.basePrice}
              onChange={(event) =>
                setForm((current) => ({
                  ...current,
                  basePrice: event.target.value,
                }))
              }
              error={errors['basePrice']}
            />
            <AdminInputField
              id="product-currency"
              label="Currency"
              value={form.currency}
              onChange={(event) =>
                setForm((current) => ({
                  ...current,
                  currency: event.target.value,
                }))
              }
              error={errors['currency']}
            />
          </div>
          <AdminSelectField
            id="product-status"
            label="Status"
            value={form.status}
            onChange={(event) =>
              setForm((current) => ({
                ...current,
                status: event.target.value as ProductStatus,
              }))
            }
            error={errors['status']}
          >
            <option value="DRAFT">Draft</option>
            <option value="ACTIVE" disabled={product.status !== 'ACTIVE'}>
              Active (published)
            </option>
            <option value="ARCHIVED">Archived</option>
          </AdminSelectField>
          <div className="flex items-end pb-1">
            <AdminCheckboxField
              id="product-featured"
              label="Featured on the home page"
              checked={form.isFeatured}
              onChange={(event) =>
                setForm((current) => ({
                  ...current,
                  isFeatured: event.target.checked,
                }))
              }
            />
          </div>
        </div>
        <AdminInputField
          id="product-short-description"
          label="Short description"
          value={form.shortDescription}
          onChange={(event) =>
            setForm((current) => ({
              ...current,
              shortDescription: event.target.value,
            }))
          }
          error={errors['shortDescription']}
        />
        <AdminTextAreaField
          id="product-description"
          label="Description"
          value={form.description}
          onChange={(event) =>
            setForm((current) => ({
              ...current,
              description: event.target.value,
            }))
          }
          error={errors['description']}
        />

        <div className="flex flex-wrap items-center gap-2">
          <button
            type="submit"
            disabled={save.isPending}
            className={adminButtonPrimary}
          >
            {save.isPending ? 'Saving…' : 'Save details'}
          </button>
          {product.status !== 'ACTIVE' ? (
            <button
              type="button"
              onClick={() => {
                setNotice(null);
                setFormError(null);
                setErrors({});
                save.mutate('ACTIVE');
              }}
              disabled={!canPublish || save.isPending}
              aria-describedby={
                canPublish ? undefined : 'publish-preconditions'
              }
              className={adminButtonSecondary}
            >
              Publish product
            </button>
          ) : null}
        </div>
        {product.status !== 'ACTIVE' && !canPublish ? (
          <p id="publish-preconditions" className="text-sm text-ink-muted">
            To publish, add {missingPreconditions.join(' and ')}.
          </p>
        ) : null}
      </form>
    </section>
  );
}

function ProductColorsSection({
  product,
  allColors,
  onStale,
}: {
  product: AdminProductDetailResponse;
  allColors: { id: number; name: string; hexCode: string; isActive: boolean }[];
  onStale: () => void;
}) {
  const queryClient = useQueryClient();
  const handleError = useStaleAwareError(onStale);
  const [colorId, setColorId] = useState('');
  const [displayOrder, setDisplayOrder] = useState('0');
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [formError, setFormError] = useState<string | null>(null);

  const attachedIds = new Set(product.colors.map((color) => color.colorId));
  const available = allColors.filter((color) => !attachedIds.has(color.id));

  const attach = useMutation({
    mutationFn: () =>
      attachAdminProductColor(product.id, {
        colorId: Number(colorId),
        displayOrder: parseNonNegativeInt(displayOrder),
      }),
    onSuccess: () => {
      setColorId('');
      setDisplayOrder('0');
      setErrors({});
      setFormError(null);
      invalidateCatalogQueries(queryClient);
    },
    onError: (error) => {
      const problem = problemFromError(error);
      const fields = fieldErrorMap(problem);
      setErrors(fields);
      setFormError(Object.keys(fields).length > 0 ? null : handleError(error));
    },
  });

  const onSubmit = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    if (!colorId) {
      setErrors({ colorId: 'Choose a colour to add.' });
      setFormError(null);
      return;
    }
    setErrors({});
    setFormError(null);
    attach.mutate();
  };

  return (
    <section
      aria-labelledby="product-colors-heading"
      className="flex flex-col gap-4 rounded-soft border border-line bg-white/85 p-5 shadow-sm sm:p-6"
    >
      <h2
        id="product-colors-heading"
        className="font-display text-2xl font-medium tracking-tight"
      >
        Colours
      </h2>

      {product.colors.length === 0 ? (
        <p className="text-sm text-ink-muted">
          No colours attached yet. Attach at least one colour before adding
          variants.
        </p>
      ) : (
        <ul className="flex flex-col divide-y divide-line">
          {product.colors.map((color) => (
            <ProductColorRow
              key={`${color.productColorId}-${color.displayOrder}-${color.isActive}`}
              product={product}
              color={color}
              onStale={onStale}
            />
          ))}
        </ul>
      )}

      <form
        onSubmit={onSubmit}
        noValidate
        aria-label="Add product colour"
        className="flex flex-col gap-3 border-t border-line pt-5 sm:flex-row sm:items-end"
      >
        <div className="flex-1">
          <AdminSelectField
            id="product-color-add"
            label="Add colour"
            value={colorId}
            onChange={(event) => setColorId(event.target.value)}
            error={errors['colorId']}
          >
            <option value="">Choose a colour</option>
            {available.map((color) => (
              <option key={color.id} value={color.id}>
                {color.name}
                {color.isActive ? '' : ' (inactive)'}
              </option>
            ))}
          </AdminSelectField>
        </div>
        <div className="w-32">
          <AdminInputField
            id="product-color-order"
            label="Order"
            type="number"
            min={0}
            value={displayOrder}
            onChange={(event) => setDisplayOrder(event.target.value)}
            error={errors['displayOrder']}
          />
        </div>
        <button
          type="submit"
          disabled={attach.isPending || available.length === 0}
          className={adminButtonPrimary}
        >
          {attach.isPending ? 'Adding…' : 'Add colour'}
        </button>
      </form>
      {available.length === 0 && allColors.length > 0 ? (
        <p className="text-xs text-ink-muted">
          Every colour is already attached to this product.
        </p>
      ) : null}
      {formError ? <Alert tone="error">{formError}</Alert> : null}
    </section>
  );
}

function ProductColorRow({
  product,
  color,
  onStale,
}: {
  product: AdminProductDetailResponse;
  color: AdminProductColorResponse;
  onStale: () => void;
}) {
  const queryClient = useQueryClient();
  const handleError = useStaleAwareError(onStale);
  const [displayOrder, setDisplayOrder] = useState(String(color.displayOrder));
  const [isActive, setIsActive] = useState(color.isActive);
  const [rowError, setRowError] = useState<string | null>(null);

  const update = useMutation({
    mutationFn: () =>
      updateAdminProductColor(product.id, color.productColorId, {
        displayOrder: parseNonNegativeInt(displayOrder),
        isActive,
      }),
    onSuccess: () => {
      setRowError(null);
      invalidateCatalogQueries(queryClient);
    },
    onError: (error) => setRowError(handleError(error)),
  });

  const remove = useMutation({
    mutationFn: () => deleteAdminProductColor(product.id, color.productColorId),
    onSuccess: () => {
      setRowError(null);
      invalidateCatalogQueries(queryClient);
    },
    onError: (error) => setRowError(handleError(error)),
  });

  return (
    <li className="flex flex-col gap-3 py-3">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div className="flex items-center gap-3">
          <span
            aria-hidden="true"
            className="size-8 rounded-full border border-line"
            style={{ backgroundColor: color.hexCode }}
          />
          <div>
            <p className="font-medium text-ink">{color.name}</p>
            <p className="text-xs text-ink-muted">/{color.slug}</p>
          </div>
        </div>
        <div className="flex flex-wrap items-end gap-2">
          <div className="w-24">
            <label
              htmlFor={`product-color-order-${color.productColorId}`}
              className="text-xs font-medium text-ink"
            >
              Order
            </label>
            <input
              id={`product-color-order-${color.productColorId}`}
              type="number"
              min={0}
              value={displayOrder}
              onChange={(event) => setDisplayOrder(event.target.value)}
              className="min-h-touch w-full rounded-soft border border-line bg-white px-2.5 text-sm text-ink"
            />
          </div>
          <AdminCheckboxField
            id={`product-color-active-${color.productColorId}`}
            label="Active"
            checked={isActive}
            onChange={(event) => setIsActive(event.target.checked)}
          />
          <button
            type="button"
            onClick={() => update.mutate()}
            disabled={update.isPending}
            aria-label={`Save colour ${color.name}`}
            className={adminButtonSecondary}
          >
            Save
          </button>
          <button
            type="button"
            onClick={() => remove.mutate()}
            disabled={remove.isPending}
            aria-label={`Remove colour ${color.name}`}
            className={adminButtonDanger}
          >
            Remove
          </button>
        </div>
      </div>
      {rowError ? <Alert tone="error">{rowError}</Alert> : null}
    </li>
  );
}

function ProductVariantsSection({
  product,
  sizes,
  onStale,
}: {
  product: AdminProductDetailResponse;
  sizes: { id: number; code: string; label: string; isActive: boolean }[];
  onStale: () => void;
}) {
  const queryClient = useQueryClient();
  const handleError = useStaleAwareError(onStale);
  const [form, setForm] = useState({
    productColorId: '',
    sizeId: '',
    sku: '',
    priceOverride: '',
    initialStock: '',
  });
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [formError, setFormError] = useState<string | null>(null);

  const create = useMutation({
    mutationFn: () => {
      const clientErrors: Record<string, string> = {};
      if (!form.productColorId)
        clientErrors['productColorId'] = 'Choose a colour.';
      if (!form.sizeId) clientErrors['sizeId'] = 'Choose a size.';
      if (!form.sku.trim()) clientErrors['sku'] = 'SKU is required.';
      const override =
        form.priceOverride.trim() === '' ? null : Number(form.priceOverride);
      if (override !== null && (!Number.isFinite(override) || override < 0)) {
        clientErrors['priceOverride'] = 'Enter a price of 0 or more.';
      }
      const stock =
        form.initialStock.trim() === ''
          ? null
          : Number.parseInt(form.initialStock, 10);
      if (stock !== null && (!Number.isFinite(stock) || stock < 0)) {
        clientErrors['initialStock'] = 'Enter a whole number of 0 or more.';
      }
      if (Object.keys(clientErrors).length > 0) {
        setErrors(clientErrors);
        return Promise.reject(new Error('client-validation'));
      }
      setErrors({});
      return createAdminVariant(product.id, {
        productColorId: Number(form.productColorId),
        sizeId: Number(form.sizeId),
        sku: form.sku.trim(),
        priceOverride: override,
        initialStock: stock,
      });
    },
    onSuccess: () => {
      setForm({
        productColorId: '',
        sizeId: '',
        sku: '',
        priceOverride: '',
        initialStock: '',
      });
      setErrors({});
      setFormError(null);
      invalidateCatalogQueries(queryClient);
    },
    onError: (error) => {
      if (error instanceof Error && error.message === 'client-validation') {
        setFormError(null);
        return;
      }
      const problem = problemFromError(error);
      const fields = fieldErrorMap(problem);
      setErrors(fields);
      setFormError(Object.keys(fields).length > 0 ? null : handleError(error));
    },
  });

  const onSubmit = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    setFormError(null);
    create.mutate();
  };

  return (
    <section
      aria-labelledby="product-variants-heading"
      className="flex flex-col gap-4 rounded-soft border border-line bg-white/85 p-5 shadow-sm sm:p-6"
    >
      <h2
        id="product-variants-heading"
        className="font-display text-2xl font-medium tracking-tight"
      >
        Variants &amp; prices
      </h2>

      {product.variants.length === 0 ? (
        <p className="text-sm text-ink-muted">
          No variants yet. Add a colour and size combination with its own SKU.
        </p>
      ) : (
        <div className="overflow-x-auto">
          <table className="w-full min-w-[860px] text-left text-sm">
            <thead className="border-b border-line text-xs tracking-[0.12em] text-ink-muted uppercase">
              <tr>
                <th scope="col" className="py-2 pr-3">
                  Colour
                </th>
                <th scope="col" className="py-2 pr-3">
                  Size
                </th>
                <th scope="col" className="py-2 pr-3">
                  SKU
                </th>
                <th scope="col" className="py-2 pr-3">
                  Price
                </th>
                <th scope="col" className="py-2 pr-3">
                  Stock
                </th>
                <th scope="col" className="py-2">
                  Actions
                </th>
              </tr>
            </thead>
            <tbody className="divide-y divide-line">
              {product.variants.map((variant) => (
                <VariantRow
                  key={`${variant.variantId}-${variant.version}-${variant.isActive}-${variant.priceOverride ?? ''}`}
                  product={product}
                  variant={variant}
                  onStale={onStale}
                />
              ))}
            </tbody>
          </table>
        </div>
      )}

      <form
        onSubmit={onSubmit}
        noValidate
        aria-label="Add variant"
        className="flex flex-col gap-3 border-t border-line pt-5"
      >
        <h3 className="text-base font-medium text-ink">Add variant</h3>
        {formError ? <Alert tone="error">{formError}</Alert> : null}
        <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
          <AdminSelectField
            id="variant-color"
            label="Colour"
            value={form.productColorId}
            onChange={(event) =>
              setForm((current) => ({
                ...current,
                productColorId: event.target.value,
              }))
            }
            error={errors['productColorId']}
          >
            <option value="">Choose a colour</option>
            {product.colors.map((color) => (
              <option key={color.productColorId} value={color.productColorId}>
                {color.name}
                {color.isActive ? '' : ' (inactive)'}
              </option>
            ))}
          </AdminSelectField>
          <AdminSelectField
            id="variant-size"
            label="Size"
            value={form.sizeId}
            onChange={(event) =>
              setForm((current) => ({
                ...current,
                sizeId: event.target.value,
              }))
            }
            error={errors['sizeId']}
          >
            <option value="">Choose a size</option>
            {sizes.map((size) => (
              <option key={size.id} value={size.id}>
                {size.label} ({size.code}){size.isActive ? '' : ' (inactive)'}
              </option>
            ))}
          </AdminSelectField>
          <AdminInputField
            id="variant-sku"
            label="SKU"
            value={form.sku}
            onChange={(event) =>
              setForm((current) => ({ ...current, sku: event.target.value }))
            }
            error={errors['sku']}
            hint="Immutable once created."
          />
          <AdminInputField
            id="variant-price-override"
            label="Price override (optional)"
            type="number"
            inputMode="decimal"
            min="0"
            step="0.01"
            value={form.priceOverride}
            onChange={(event) =>
              setForm((current) => ({
                ...current,
                priceOverride: event.target.value,
              }))
            }
            error={errors['priceOverride']}
            hint="Leave blank to use the product base price."
          />
          <AdminInputField
            id="variant-initial-stock"
            label="Initial stock (optional)"
            type="number"
            inputMode="numeric"
            min="0"
            step="1"
            value={form.initialStock}
            onChange={(event) =>
              setForm((current) => ({
                ...current,
                initialStock: event.target.value,
              }))
            }
            error={errors['initialStock']}
          />
        </div>
        <div>
          <button
            type="submit"
            disabled={create.isPending || product.colors.length === 0}
            className={adminButtonPrimary}
          >
            {create.isPending ? 'Adding…' : 'Add variant'}
          </button>
          {product.colors.length === 0 ? (
            <p className="mt-2 text-xs text-ink-muted">
              Attach a colour to the product before adding variants.
            </p>
          ) : null}
        </div>
      </form>
    </section>
  );
}

function VariantRow({
  product,
  variant,
  onStale,
}: {
  product: AdminProductDetailResponse;
  variant: AdminVariantResponse;
  onStale: () => void;
}) {
  const queryClient = useQueryClient();
  const handleError = useStaleAwareError(onStale);
  const [editing, setEditing] = useState(false);
  const [priceOverride, setPriceOverride] = useState(
    variant.priceOverride ?? '',
  );
  const [isActive, setIsActive] = useState(variant.isActive);
  const [rowError, setRowError] = useState<string | null>(null);

  const colourName =
    product.colors.find(
      (color) => color.productColorId === variant.productColorId,
    )?.name ?? '—';

  const update = useMutation({
    mutationFn: () =>
      updateAdminVariant(product.id, variant.variantId, {
        priceOverride:
          priceOverride.trim() === '' ? null : Number(priceOverride),
        isActive,
        version: variant.version,
      }),
    onSuccess: () => {
      setEditing(false);
      setRowError(null);
      invalidateCatalogQueries(queryClient);
    },
    onError: (error) => setRowError(handleError(error)),
  });

  const remove = useMutation({
    mutationFn: () => deleteAdminVariant(product.id, variant.variantId),
    onSuccess: () => {
      setRowError(null);
      invalidateCatalogQueries(queryClient);
    },
    onError: (error) => setRowError(handleError(error)),
  });

  return (
    <>
      <tr>
        <td className="py-3 pr-3">{colourName}</td>
        <td className="py-3 pr-3">{variant.sizeLabel}</td>
        <td className="py-3 pr-3 font-mono text-xs">{variant.sku}</td>
        <td className="py-3 pr-3">
          {editing ? (
            <div className="flex flex-col gap-1">
              <label
                htmlFor={`variant-override-${variant.variantId}`}
                className="sr-only"
              >
                Price override
              </label>
              <input
                id={`variant-override-${variant.variantId}`}
                type="number"
                min="0"
                step="0.01"
                value={priceOverride}
                placeholder="Base price"
                onChange={(event) => setPriceOverride(event.target.value)}
                className="min-h-touch w-28 rounded-soft border border-line bg-white px-2.5 text-sm text-ink"
              />
              <span className="text-xs text-ink-muted">
                Effective: <Price amount={variant.effectivePrice} />
              </span>
            </div>
          ) : (
            <div>
              <p className="font-medium">
                <Price amount={variant.effectivePrice} />
              </p>
              <p className="text-xs text-ink-muted">
                {variant.priceOverride === null
                  ? 'Base price'
                  : `Override ${variant.priceOverride}`}
              </p>
            </div>
          )}
        </td>
        <td className="py-3 pr-3">
          <p>{variant.inventory.availableQuantity} available</p>
          <p className="text-xs text-ink-muted">
            {variant.inventory.quantityOnHand} on hand ·{' '}
            {variant.inventory.quantityReserved} reserved ·{' '}
            {variant.inventory.lowStock ? 'Low stock' : 'Healthy'}
          </p>
          {editing ? (
            <AdminCheckboxField
              id={`variant-active-${variant.variantId}`}
              label="Active"
              checked={isActive}
              onChange={(event) => setIsActive(event.target.checked)}
            />
          ) : (
            <p className="text-xs text-ink-muted">
              {variant.isActive ? 'Active' : 'Inactive'}
            </p>
          )}
        </td>
        <td className="py-3">
          <div className="flex flex-wrap items-center gap-2">
            {editing ? (
              <>
                <button
                  type="button"
                  onClick={() => update.mutate()}
                  disabled={update.isPending}
                  aria-label={`Save variant ${variant.sku}`}
                  className={adminButtonPrimary}
                >
                  Save
                </button>
                <button
                  type="button"
                  onClick={() => {
                    setEditing(false);
                    setPriceOverride(variant.priceOverride ?? '');
                    setIsActive(variant.isActive);
                  }}
                  className={adminButtonSecondary}
                >
                  Cancel
                </button>
              </>
            ) : (
              <>
                <button
                  type="button"
                  onClick={() => setEditing(true)}
                  aria-label={`Edit variant ${variant.sku}`}
                  className={adminButtonSecondary}
                >
                  Edit
                </button>
                <button
                  type="button"
                  onClick={() => remove.mutate()}
                  disabled={remove.isPending}
                  aria-label={`Remove variant ${variant.sku}`}
                  className={adminButtonDanger}
                >
                  Remove
                </button>
              </>
            )}
          </div>
        </td>
      </tr>
      {rowError ? (
        <tr>
          <td colSpan={6} className="pb-3">
            <Alert tone="error">{rowError}</Alert>
          </td>
        </tr>
      ) : null}
    </>
  );
}

function ProductImagesSection({
  product,
  onStale,
}: {
  product: AdminProductDetailResponse;
  onStale: () => void;
}) {
  const queryClient = useQueryClient();
  const handleError = useStaleAwareError(onStale);
  const [file, setFile] = useState<File | null>(null);
  const [fileInputKey, setFileInputKey] = useState(0);
  const [altText, setAltText] = useState('');
  const [productColorId, setProductColorId] = useState('');
  const [displayOrder, setDisplayOrder] = useState('');
  const [isPrimary, setIsPrimary] = useState(false);
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [formError, setFormError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  const upload = useMutation({
    mutationFn: () => {
      if (file === null) {
        setErrors({ file: 'Choose an image file to upload.' });
        return Promise.reject(new Error('client-validation'));
      }
      if (!altText.trim()) {
        setErrors({ altText: 'Describe the image for screen readers.' });
        return Promise.reject(new Error('client-validation'));
      }
      setErrors({});
      return uploadAdminProductImage(product.id, {
        file,
        altText: altText.trim(),
        productColorId: productColorId ? Number(productColorId) : null,
        displayOrder:
          displayOrder.trim() === '' ? null : parseNonNegativeInt(displayOrder),
        isPrimary,
      });
    },
    onSuccess: () => {
      setFile(null);
      setFileInputKey((current) => current + 1);
      setAltText('');
      setProductColorId('');
      setDisplayOrder('');
      setIsPrimary(false);
      setErrors({});
      setFormError(null);
      setNotice('Image uploaded.');
      invalidateCatalogQueries(queryClient);
    },
    onError: (error) => {
      setNotice(null);
      if (error instanceof Error && error.message === 'client-validation') {
        setFormError(null);
        return;
      }
      const problem = problemFromError(error);
      const fields = fieldErrorMap(problem);
      setErrors(fields);
      setFormError(Object.keys(fields).length > 0 ? null : handleError(error));
    },
  });

  const onFileChange = (event: ChangeEvent<HTMLInputElement>) => {
    const chosen = event.target.files?.[0] ?? null;
    setFile(chosen);
  };

  const onSubmit = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    setNotice(null);
    setFormError(null);
    upload.mutate();
  };

  const orderedImages = [...product.images].sort(
    (left, right) =>
      left.displayOrder - right.displayOrder || left.id - right.id,
  );

  return (
    <section
      aria-labelledby="product-images-heading"
      className="flex flex-col gap-4 rounded-soft border border-line bg-white/85 p-5 shadow-sm sm:p-6"
    >
      <div>
        <h2
          id="product-images-heading"
          className="font-display text-2xl font-medium tracking-tight"
        >
          Images
        </h2>
        <p className="mt-1 text-sm text-ink-muted">
          JPEG, PNG or WebP up to 5 MB. Exactly one image is primary while any
          image exists; uploading the first image makes it primary
          automatically.
        </p>
      </div>

      {product.images.length === 0 ? (
        <p className="text-sm text-ink-muted">No images uploaded yet.</p>
      ) : (
        <ul className="grid gap-4 sm:grid-cols-2">
          {orderedImages.map((image) => (
            <ImageRow
              key={`${image.id}-${image.altText}-${image.displayOrder}-${image.productColorId ?? 'none'}-${image.isPrimary}`}
              product={product}
              image={image}
              onStale={onStale}
            />
          ))}
        </ul>
      )}

      <form
        onSubmit={onSubmit}
        noValidate
        aria-label="Upload image"
        className="flex flex-col gap-3 border-t border-line pt-5"
      >
        <h3 className="text-base font-medium text-ink">Upload image</h3>
        {formError ? <Alert tone="error">{formError}</Alert> : null}
        {notice ? <Alert tone="success">{notice}</Alert> : null}
        <div className="grid gap-4 sm:grid-cols-2">
          <div className="flex flex-col gap-1.5">
            <label
              htmlFor="product-image-file"
              className="text-sm font-medium text-ink"
            >
              Image file
            </label>
            <input
              key={fileInputKey}
              id="product-image-file"
              type="file"
              accept="image/jpeg,image/png,image/webp"
              onChange={onFileChange}
              aria-invalid={errors['file'] ? true : undefined}
              aria-describedby={
                errors['file'] ? 'product-image-file-error' : undefined
              }
              className="min-h-touch w-full rounded-soft border border-line bg-white px-3 py-2 text-sm text-ink file:mr-3 file:rounded-pill file:border-0 file:bg-offwhite file:px-3 file:py-1.5 file:text-sm file:font-medium"
            />
            {errors['file'] ? (
              <p
                id="product-image-file-error"
                role="alert"
                className="rounded-soft bg-blush/45 px-2.5 py-1.5 text-sm font-medium text-ink"
              >
                {errors['file']}
              </p>
            ) : null}
          </div>
          <AdminInputField
            id="product-image-alt"
            label="Alt text"
            value={altText}
            onChange={(event) => setAltText(event.target.value)}
            error={errors['altText']}
          />
          <AdminSelectField
            id="product-image-color"
            label="Colour (optional)"
            value={productColorId}
            onChange={(event) => setProductColorId(event.target.value)}
            error={errors['productColorId']}
          >
            <option value="">Shared across colours</option>
            {product.colors.map((color) => (
              <option key={color.productColorId} value={color.productColorId}>
                {color.name}
              </option>
            ))}
          </AdminSelectField>
          <div className="grid grid-cols-[1fr_auto] items-end gap-3">
            <AdminInputField
              id="product-image-order"
              label="Display order (optional)"
              type="number"
              min={0}
              value={displayOrder}
              onChange={(event) => setDisplayOrder(event.target.value)}
              error={errors['displayOrder']}
            />
            <div className="pb-1">
              <AdminCheckboxField
                id="product-image-primary"
                label="Primary image"
                checked={isPrimary}
                onChange={(event) => setIsPrimary(event.target.checked)}
              />
            </div>
          </div>
        </div>
        <div>
          <button
            type="submit"
            disabled={upload.isPending}
            className={adminButtonPrimary}
          >
            {upload.isPending ? 'Uploading…' : 'Upload image'}
          </button>
        </div>
      </form>
    </section>
  );
}

function ImageRow({
  product,
  image,
  onStale,
}: {
  product: AdminProductDetailResponse;
  image: AdminImageResponse;
  onStale: () => void;
}) {
  const queryClient = useQueryClient();
  const handleError = useStaleAwareError(onStale);
  const [altText, setAltText] = useState(image.altText);
  const [productColorId, setProductColorId] = useState(
    image.productColorId === null ? '' : String(image.productColorId),
  );
  const [displayOrder, setDisplayOrder] = useState(String(image.displayOrder));
  const [isPrimary, setIsPrimary] = useState(image.isPrimary);
  const [rowError, setRowError] = useState<string | null>(null);

  const update = useMutation({
    mutationFn: () =>
      updateAdminProductImage(product.id, image.id, {
        altText: altText.trim() || image.altText,
        productColorId: productColorId ? Number(productColorId) : null,
        displayOrder: parseNonNegativeInt(displayOrder),
        isPrimary,
      }),
    onSuccess: () => {
      setRowError(null);
      invalidateCatalogQueries(queryClient);
    },
    onError: (error) => setRowError(handleError(error)),
  });

  const remove = useMutation({
    mutationFn: () => deleteAdminProductImage(product.id, image.id),
    onSuccess: () => {
      setRowError(null);
      invalidateCatalogQueries(queryClient);
    },
    onError: (error) => setRowError(handleError(error)),
  });

  return (
    <li className="flex flex-col gap-3 rounded-soft border border-line bg-white p-3">
      <div className="flex gap-3">
        <img
          src={image.url}
          alt={image.altText}
          className="size-24 shrink-0 rounded-soft border border-line object-cover"
        />
        <div className="flex min-w-0 flex-1 flex-col gap-2">
          <AdminInputField
            id={`image-alt-${image.id}`}
            label="Alt text"
            value={altText}
            onChange={(event) => setAltText(event.target.value)}
            error={undefined}
          />
          <div className="grid grid-cols-2 gap-2">
            <AdminSelectField
              id={`image-color-${image.id}`}
              label="Colour"
              value={productColorId}
              onChange={(event) => setProductColorId(event.target.value)}
            >
              <option value="">Shared</option>
              {product.colors.map((color) => (
                <option key={color.productColorId} value={color.productColorId}>
                  {color.name}
                </option>
              ))}
            </AdminSelectField>
            <div>
              <label
                htmlFor={`image-order-${image.id}`}
                className="text-sm font-medium text-ink"
              >
                Order
              </label>
              <input
                id={`image-order-${image.id}`}
                type="number"
                min={0}
                value={displayOrder}
                onChange={(event) => setDisplayOrder(event.target.value)}
                className="min-h-touch w-full rounded-soft border border-line bg-white px-3 text-sm text-ink"
              />
            </div>
          </div>
        </div>
      </div>
      <div className="flex flex-wrap items-center justify-between gap-2">
        <AdminCheckboxField
          id={`image-primary-${image.id}`}
          label="Primary image"
          checked={isPrimary}
          onChange={(event) => setIsPrimary(event.target.checked)}
        />
        <div className="flex flex-wrap items-center gap-2">
          <button
            type="button"
            onClick={() => update.mutate()}
            disabled={update.isPending}
            aria-label={`Save image ${image.id}`}
            className={adminButtonSecondary}
          >
            Save
          </button>
          <button
            type="button"
            onClick={() => remove.mutate()}
            disabled={remove.isPending}
            aria-label={`Delete image ${image.id}`}
            className={adminButtonDanger}
          >
            Delete
          </button>
        </div>
      </div>
      {rowError ? <Alert tone="error">{rowError}</Alert> : null}
    </li>
  );
}

function DeleteDraftSection({
  product,
}: {
  product: AdminProductDetailResponse;
}) {
  const queryClient = useQueryClient();
  const navigate = useNavigate();
  const [error, setError] = useState<string | null>(null);

  const remove = useMutation({
    mutationFn: () => deleteAdminProduct(product.id),
    onSuccess: () => {
      invalidateCatalogQueries(queryClient);
      navigate('/admin/products', { replace: true });
    },
    onError: (errorValue) =>
      setError(messageForProblem(problemFromError(errorValue))),
  });

  if (product.status !== 'DRAFT') {
    return null;
  }

  return (
    <section className="flex flex-col gap-3 rounded-soft border border-line bg-white/85 p-5 shadow-sm sm:p-6">
      <h2 className="font-display text-xl font-medium">Delete draft</h2>
      <p className="text-sm text-ink-muted">
        Drafts can be deleted only while none of their variants have stock
        movements.
      </p>
      {error ? <Alert tone="error">{error}</Alert> : null}
      <div>
        <button
          type="button"
          onClick={() => {
            setError(null);
            remove.mutate();
          }}
          disabled={remove.isPending}
          className={adminButtonDanger}
        >
          {remove.isPending ? 'Deleting…' : 'Delete draft'}
        </button>
      </div>
    </section>
  );
}

export default AdminProductEditorPage;

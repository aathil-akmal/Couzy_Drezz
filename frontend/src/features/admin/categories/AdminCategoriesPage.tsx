import { useState, type FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { Alert } from '../../../components/ui/Alert';
import { EmptyState, ErrorState } from '../../../components/common/States';
import {
  fieldErrorMap,
  messageForProblem,
  problemFromError,
} from '../../../lib/errors';
import { Link } from 'react-router-dom';
import {
  AdminCheckboxField,
  AdminInputField,
  AdminSelectField,
  AdminTextAreaField,
  adminButtonPrimary,
  adminButtonDanger,
  adminButtonSecondary,
} from '../components/AdminFields';
import {
  createAdminCategory,
  createAdminColor,
  createAdminSize,
  deleteAdminCategory,
  deleteAdminColor,
  deleteAdminSize,
  updateAdminCategory,
  updateAdminColor,
  updateAdminSize,
} from '../api/adminCatalog';
import {
  invalidateCatalogQueries,
  useAdminCategories,
  useAdminColors,
  useAdminSizes,
} from '../hooks/useAdminCatalog';
import type {
  AdminCategoryNode,
  CategoryInput,
  ColorInput,
  SizeCreateInput,
  SizeUpdateInput,
} from '../model/types';

interface FlatAdminCategory {
  node: AdminCategoryNode;
  depth: number;
}

function flattenAdminTree(
  nodes: AdminCategoryNode[],
  depth = 0,
): FlatAdminCategory[] {
  const rows: FlatAdminCategory[] = [];
  for (const node of nodes) {
    rows.push({ node, depth });
    rows.push(...flattenAdminTree(node.children, depth + 1));
  }
  return rows;
}

const emptyCategoryForm = {
  name: '',
  slug: '',
  description: '',
  parentId: '',
  displayOrder: '0',
  isActive: true,
};

const emptyColorForm = {
  name: '',
  slug: '',
  hexCode: '#F2C9CE',
  isActive: true,
};

const emptySizeForm = {
  code: '',
  label: '',
  displayOrder: '0',
  isActive: true,
};

export function AdminCategoriesPage() {
  return (
    <div className="flex flex-col gap-8">
      <div>
        <p className="text-xs font-medium tracking-[0.16em] text-ink-muted uppercase">
          Catalogue
        </p>
        <h1 className="mt-2 font-display text-3xl font-medium tracking-tight sm:text-4xl">
          Categories, colours and sizes
        </h1>
        <p className="mt-2 max-w-2xl text-sm text-ink-muted">
          Organise departments, swatches and sizes used by products and shop
          filters. Items still referenced by products cannot be deleted — turn
          off “Active” instead.
        </p>
      </div>

      <CategorySection />
      <ColorSection />
      <SizeSection />
    </div>
  );
}

/** Categories-only admin route. */
export function AdminCategoriesOnlyPage() {
  return (
    <div className="flex flex-col gap-8">
      <div>
        <p className="text-xs font-medium tracking-[0.16em] text-ink-muted uppercase">
          Catalogue
        </p>
        <h1 className="mt-2 font-display text-3xl font-medium tracking-tight sm:text-4xl">
          Categories
        </h1>
        <p className="mt-2 max-w-2xl text-sm text-ink-muted">
          Organise departments and subcategories shown in the storefront tree,
          breadcrumbs and filters.
        </p>
      </div>
      <CategorySection />
      <div>
        <Link
          to="/admin/attributes"
          className="inline-flex min-h-touch items-center text-sm font-medium text-ink underline decoration-line underline-offset-4 hover:decoration-ink"
        >
          Manage colours and sizes
        </Link>
      </div>
    </div>
  );
}

/** Colours and sizes admin route. */
export function AdminAttributesPage() {
  return (
    <div className="flex flex-col gap-8">
      <div>
        <p className="text-xs font-medium tracking-[0.16em] text-ink-muted uppercase">
          Catalogue
        </p>
        <h1 className="mt-2 font-display text-3xl font-medium tracking-tight sm:text-4xl">
          Colours and sizes
        </h1>
        <p className="mt-2 max-w-2xl text-sm text-ink-muted">
          Swatches and sizes used by products, variants and the shop filters.
          Items still referenced by products cannot be deleted — turn off
          “Active” instead.
        </p>
      </div>
      <ColorSection />
      <SizeSection />
      <div>
        <Link
          to="/admin/categories"
          className="inline-flex min-h-touch items-center text-sm font-medium text-ink underline decoration-line underline-offset-4 hover:decoration-ink"
        >
          Manage categories
        </Link>
      </div>
    </div>
  );
}

function CategorySection() {
  const queryClient = useQueryClient();
  const categories = useAdminCategories();
  const [form, setForm] = useState(emptyCategoryForm);
  const [editingId, setEditingId] = useState<number | null>(null);
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [formError, setFormError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [deleteError, setDeleteError] = useState<string | null>(null);

  const rows = flattenAdminTree(categories.data ?? []);

  const resetForm = () => {
    setForm(emptyCategoryForm);
    setEditingId(null);
    setErrors({});
    setFormError(null);
  };

  const save = useMutation({
    mutationFn: () => {
      const payload: CategoryInput = {
        name: form.name.trim(),
        slug: form.slug.trim(),
        description: form.description.trim() || null,
        parentId: form.parentId ? Number(form.parentId) : null,
        displayOrder: Math.max(0, Number.parseInt(form.displayOrder, 10) || 0),
        isActive: form.isActive,
      };
      return editingId === null
        ? createAdminCategory(payload)
        : updateAdminCategory(editingId, payload);
    },
    onSuccess: (saved) => {
      setNotice(
        editingId === null
          ? `Created category “${saved.name}”.`
          : `Updated category “${saved.name}”.`,
      );
      resetForm();
      invalidateCatalogQueries(queryClient);
    },
    onError: (error) => {
      const problem = problemFromError(error);
      const fields = fieldErrorMap(problem);
      setErrors(fields);
      setNotice(null);
      setFormError(
        Object.keys(fields).length > 0 ? null : messageForProblem(problem),
      );
    },
  });

  const remove = useMutation({
    mutationFn: (id: number) => deleteAdminCategory(id),
    onSuccess: () => {
      setDeleteError(null);
      invalidateCatalogQueries(queryClient);
    },
    onError: (error) =>
      setDeleteError(messageForProblem(problemFromError(error))),
  });

  const onSubmit = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    setNotice(null);
    setFormError(null);
    setErrors({});
    save.mutate();
  };

  const startEdit = (node: AdminCategoryNode) => {
    setEditingId(node.id);
    setForm({
      name: node.name,
      slug: node.slug,
      description: node.description ?? '',
      parentId: node.parentId === null ? '' : String(node.parentId),
      displayOrder: String(node.displayOrder),
      isActive: node.isActive,
    });
    setErrors({});
    setFormError(null);
    setNotice(null);
  };

  return (
    <section
      aria-labelledby="admin-categories-heading"
      className="flex flex-col gap-4 rounded-soft border border-line bg-white/85 p-5 shadow-sm sm:p-6"
    >
      <h2
        id="admin-categories-heading"
        className="font-display text-2xl font-medium tracking-tight"
      >
        Categories
      </h2>

      {categories.isPending ? (
        <p role="status" className="text-sm text-ink-muted">
          Loading categories…
        </p>
      ) : categories.isError ? (
        <ErrorState
          title="We couldn’t load categories."
          onRetry={() => void categories.refetch()}
          retrying={categories.isFetching}
        />
      ) : rows.length === 0 ? (
        <EmptyState title="No categories yet">
          Create the first department below.
        </EmptyState>
      ) : (
        <ul className="flex flex-col divide-y divide-line">
          {rows.map(({ node, depth }) => (
            <li
              key={node.id}
              className="flex flex-wrap items-center justify-between gap-3 py-3"
              style={{ paddingLeft: `${depth * 16}px` }}
            >
              <div className="min-w-0">
                <p className="font-medium text-ink">
                  {node.name}{' '}
                  <span className="text-sm font-normal text-ink-muted">
                    /{node.slug}
                  </span>
                </p>
                <p className="text-xs text-ink-muted">
                  Order {node.displayOrder} ·{' '}
                  {node.isActive ? 'Active' : 'Inactive'}
                </p>
              </div>
              <div className="flex flex-wrap items-center gap-2">
                <button
                  type="button"
                  onClick={() => startEdit(node)}
                  aria-label={`Edit category ${node.name}`}
                  className={adminButtonSecondary}
                >
                  Edit
                </button>
                <button
                  type="button"
                  onClick={() => {
                    setDeleteError(null);
                    remove.mutate(node.id);
                  }}
                  disabled={remove.isPending}
                  aria-label={`Delete category ${node.name}`}
                  className={adminButtonDanger}
                >
                  Delete
                </button>
              </div>
            </li>
          ))}
        </ul>
      )}

      {deleteError ? <Alert tone="error">{deleteError}</Alert> : null}

      <form
        onSubmit={onSubmit}
        noValidate
        className="flex flex-col gap-4 border-t border-line pt-5"
        aria-label={editingId === null ? 'Create category' : 'Edit category'}
      >
        <h3 className="text-base font-medium text-ink">
          {editingId === null ? 'New category' : 'Edit category'}
        </h3>
        {formError ? <Alert tone="error">{formError}</Alert> : null}
        {notice ? <Alert tone="success">{notice}</Alert> : null}

        <div className="grid gap-4 sm:grid-cols-2">
          <AdminInputField
            id="category-name"
            label="Name"
            value={form.name}
            onChange={(event) =>
              setForm((current) => ({ ...current, name: event.target.value }))
            }
            error={errors['name']}
          />
          <AdminInputField
            id="category-slug"
            label="Slug"
            value={form.slug}
            onChange={(event) =>
              setForm((current) => ({ ...current, slug: event.target.value }))
            }
            error={errors['slug']}
            hint="Lowercase letters, digits and single hyphens."
          />
          <AdminSelectField
            id="category-parent"
            label="Parent category"
            value={form.parentId}
            onChange={(event) =>
              setForm((current) => ({
                ...current,
                parentId: event.target.value,
              }))
            }
            error={errors['parentId']}
          >
            <option value="">No parent (top-level department)</option>
            {rows
              .filter(({ node }) => node.id !== editingId)
              .map(({ node, depth }) => (
                <option key={node.id} value={node.id}>
                  {`${'— '.repeat(depth)}${node.name}`}
                </option>
              ))}
          </AdminSelectField>
          <AdminInputField
            id="category-order"
            label="Display order"
            type="number"
            min={0}
            value={form.displayOrder}
            onChange={(event) =>
              setForm((current) => ({
                ...current,
                displayOrder: event.target.value,
              }))
            }
            error={errors['displayOrder']}
          />
        </div>
        <AdminTextAreaField
          id="category-description"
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
          id="category-active"
          label="Active (visible in the storefront)"
          checked={form.isActive}
          onChange={(event) =>
            setForm((current) => ({
              ...current,
              isActive: event.target.checked,
            }))
          }
        />
        <div className="flex flex-wrap items-center gap-2">
          <button
            type="submit"
            disabled={save.isPending}
            className={adminButtonPrimary}
          >
            {save.isPending
              ? 'Saving…'
              : editingId === null
                ? 'Create category'
                : 'Save category'}
          </button>
          {editingId !== null ? (
            <button
              type="button"
              onClick={resetForm}
              className={adminButtonSecondary}
            >
              Cancel edit
            </button>
          ) : null}
        </div>
      </form>
    </section>
  );
}

function ColorSection() {
  const queryClient = useQueryClient();
  const colors = useAdminColors();
  const [form, setForm] = useState(emptyColorForm);
  const [editingId, setEditingId] = useState<number | null>(null);
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [formError, setFormError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [deleteError, setDeleteError] = useState<string | null>(null);

  const resetForm = () => {
    setForm(emptyColorForm);
    setEditingId(null);
    setErrors({});
    setFormError(null);
  };

  const save = useMutation({
    mutationFn: () => {
      const payload: ColorInput = {
        name: form.name.trim(),
        slug: form.slug.trim(),
        hexCode: form.hexCode.trim(),
        isActive: form.isActive,
      };
      return editingId === null
        ? createAdminColor(payload)
        : updateAdminColor(editingId, payload);
    },
    onSuccess: (saved) => {
      setNotice(
        editingId === null
          ? `Created colour “${saved.name}”.`
          : `Updated colour “${saved.name}”.`,
      );
      resetForm();
      invalidateCatalogQueries(queryClient);
    },
    onError: (error) => {
      const problem = problemFromError(error);
      const fields = fieldErrorMap(problem);
      setErrors(fields);
      setNotice(null);
      setFormError(
        Object.keys(fields).length > 0 ? null : messageForProblem(problem),
      );
    },
  });

  const remove = useMutation({
    mutationFn: (id: number) => deleteAdminColor(id),
    onSuccess: () => {
      setDeleteError(null);
      invalidateCatalogQueries(queryClient);
    },
    onError: (error) =>
      setDeleteError(messageForProblem(problemFromError(error))),
  });

  const onSubmit = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    setNotice(null);
    setFormError(null);
    setErrors({});
    save.mutate();
  };

  return (
    <section
      aria-labelledby="admin-colors-heading"
      className="flex flex-col gap-4 rounded-soft border border-line bg-white/85 p-5 shadow-sm sm:p-6"
    >
      <h2
        id="admin-colors-heading"
        className="font-display text-2xl font-medium tracking-tight"
      >
        Colours
      </h2>

      {colors.isPending ? (
        <p role="status" className="text-sm text-ink-muted">
          Loading colours…
        </p>
      ) : colors.isError ? (
        <ErrorState
          title="We couldn’t load colours."
          onRetry={() => void colors.refetch()}
          retrying={colors.isFetching}
        />
      ) : colors.data.length === 0 ? (
        <EmptyState title="No colours yet">
          Add the swatches used by products and filters.
        </EmptyState>
      ) : (
        <ul className="flex flex-col divide-y divide-line">
          {colors.data.map((color) => (
            <li
              key={color.id}
              className="flex flex-wrap items-center justify-between gap-3 py-3"
            >
              <div className="flex items-center gap-3">
                <span
                  aria-hidden="true"
                  className="size-8 rounded-full border border-line"
                  style={{ backgroundColor: color.hexCode }}
                />
                <div>
                  <p className="font-medium text-ink">
                    {color.name}{' '}
                    <span className="text-sm font-normal text-ink-muted">
                      /{color.slug} · {color.hexCode}
                    </span>
                  </p>
                  <p className="text-xs text-ink-muted">
                    {color.isActive ? 'Active' : 'Inactive'}
                  </p>
                </div>
              </div>
              <div className="flex flex-wrap items-center gap-2">
                <button
                  type="button"
                  onClick={() => {
                    setEditingId(color.id);
                    setForm({
                      name: color.name,
                      slug: color.slug,
                      hexCode: color.hexCode,
                      isActive: color.isActive,
                    });
                    setErrors({});
                    setFormError(null);
                    setNotice(null);
                  }}
                  aria-label={`Edit colour ${color.name}`}
                  className={adminButtonSecondary}
                >
                  Edit
                </button>
                <button
                  type="button"
                  onClick={() => {
                    setDeleteError(null);
                    remove.mutate(color.id);
                  }}
                  disabled={remove.isPending}
                  aria-label={`Delete colour ${color.name}`}
                  className={adminButtonDanger}
                >
                  Delete
                </button>
              </div>
            </li>
          ))}
        </ul>
      )}

      {deleteError ? <Alert tone="error">{deleteError}</Alert> : null}

      <form
        onSubmit={onSubmit}
        noValidate
        className="flex flex-col gap-4 border-t border-line pt-5"
        aria-label={editingId === null ? 'Create colour' : 'Edit colour'}
      >
        <h3 className="text-base font-medium text-ink">
          {editingId === null ? 'New colour' : 'Edit colour'}
        </h3>
        {formError ? <Alert tone="error">{formError}</Alert> : null}
        {notice ? <Alert tone="success">{notice}</Alert> : null}

        <div className="grid gap-4 sm:grid-cols-3">
          <AdminInputField
            id="color-name"
            label="Name"
            value={form.name}
            onChange={(event) =>
              setForm((current) => ({ ...current, name: event.target.value }))
            }
            error={errors['name']}
          />
          <AdminInputField
            id="color-slug"
            label="Slug"
            value={form.slug}
            onChange={(event) =>
              setForm((current) => ({ ...current, slug: event.target.value }))
            }
            error={errors['slug']}
          />
          <AdminInputField
            id="color-hex"
            label="Hex code"
            value={form.hexCode}
            onChange={(event) =>
              setForm((current) => ({
                ...current,
                hexCode: event.target.value,
              }))
            }
            error={errors['hexCode']}
            hint="#RRGGBB"
          />
        </div>
        <AdminCheckboxField
          id="color-active"
          label="Active (offered in shop filters and product editing)"
          checked={form.isActive}
          onChange={(event) =>
            setForm((current) => ({
              ...current,
              isActive: event.target.checked,
            }))
          }
        />
        <div className="flex flex-wrap items-center gap-2">
          <button
            type="submit"
            disabled={save.isPending}
            className={adminButtonPrimary}
          >
            {save.isPending
              ? 'Saving…'
              : editingId === null
                ? 'Create colour'
                : 'Save colour'}
          </button>
          {editingId !== null ? (
            <button
              type="button"
              onClick={resetForm}
              className={adminButtonSecondary}
            >
              Cancel edit
            </button>
          ) : null}
        </div>
      </form>
    </section>
  );
}

function SizeSection() {
  const queryClient = useQueryClient();
  const sizes = useAdminSizes();
  const [form, setForm] = useState(emptySizeForm);
  const [editingId, setEditingId] = useState<number | null>(null);
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [formError, setFormError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [deleteError, setDeleteError] = useState<string | null>(null);

  const resetForm = () => {
    setForm(emptySizeForm);
    setEditingId(null);
    setErrors({});
    setFormError(null);
  };

  const save = useMutation({
    mutationFn: () => {
      const label = form.label.trim();
      const displayOrder = Math.max(
        0,
        Number.parseInt(form.displayOrder, 10) || 0,
      );
      if (editingId === null) {
        const payload: SizeCreateInput = {
          code: form.code.trim(),
          label,
          displayOrder,
          isActive: form.isActive,
        };
        return createAdminSize(payload);
      }
      const payload: SizeUpdateInput = {
        label,
        displayOrder,
        isActive: form.isActive,
      };
      return updateAdminSize(editingId, payload);
    },
    onSuccess: (saved) => {
      setNotice(
        editingId === null
          ? `Created size “${saved.label}”.`
          : `Updated size “${saved.label}”.`,
      );
      resetForm();
      invalidateCatalogQueries(queryClient);
    },
    onError: (error) => {
      const problem = problemFromError(error);
      const fields = fieldErrorMap(problem);
      setErrors(fields);
      setNotice(null);
      setFormError(
        Object.keys(fields).length > 0 ? null : messageForProblem(problem),
      );
    },
  });

  const remove = useMutation({
    mutationFn: (id: number) => deleteAdminSize(id),
    onSuccess: () => {
      setDeleteError(null);
      invalidateCatalogQueries(queryClient);
    },
    onError: (error) =>
      setDeleteError(messageForProblem(problemFromError(error))),
  });

  const onSubmit = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    setNotice(null);
    setFormError(null);
    setErrors({});
    save.mutate();
  };

  return (
    <section
      aria-labelledby="admin-sizes-heading"
      className="flex flex-col gap-4 rounded-soft border border-line bg-white/85 p-5 shadow-sm sm:p-6"
    >
      <h2
        id="admin-sizes-heading"
        className="font-display text-2xl font-medium tracking-tight"
      >
        Sizes
      </h2>

      {sizes.isPending ? (
        <p role="status" className="text-sm text-ink-muted">
          Loading sizes…
        </p>
      ) : sizes.isError ? (
        <ErrorState
          title="We couldn’t load sizes."
          onRetry={() => void sizes.refetch()}
          retrying={sizes.isFetching}
        />
      ) : sizes.data.length === 0 ? (
        <EmptyState title="No sizes yet">
          Add the sizes offered by product variants.
        </EmptyState>
      ) : (
        <ul className="flex flex-col divide-y divide-line">
          {sizes.data.map((size) => (
            <li
              key={size.id}
              className="flex flex-wrap items-center justify-between gap-3 py-3"
            >
              <div>
                <p className="font-medium text-ink">
                  {size.label}{' '}
                  <span className="text-sm font-normal text-ink-muted">
                    {size.code}
                  </span>
                </p>
                <p className="text-xs text-ink-muted">
                  Order {size.displayOrder} ·{' '}
                  {size.isActive ? 'Active' : 'Inactive'}
                </p>
              </div>
              <div className="flex flex-wrap items-center gap-2">
                <button
                  type="button"
                  onClick={() => {
                    setEditingId(size.id);
                    setForm({
                      code: size.code,
                      label: size.label,
                      displayOrder: String(size.displayOrder),
                      isActive: size.isActive,
                    });
                    setErrors({});
                    setFormError(null);
                    setNotice(null);
                  }}
                  aria-label={`Edit size ${size.label}`}
                  className={adminButtonSecondary}
                >
                  Edit
                </button>
                <button
                  type="button"
                  onClick={() => {
                    setDeleteError(null);
                    remove.mutate(size.id);
                  }}
                  disabled={remove.isPending}
                  aria-label={`Delete size ${size.label}`}
                  className={adminButtonDanger}
                >
                  Delete
                </button>
              </div>
            </li>
          ))}
        </ul>
      )}

      {deleteError ? <Alert tone="error">{deleteError}</Alert> : null}

      <form
        onSubmit={onSubmit}
        noValidate
        className="flex flex-col gap-4 border-t border-line pt-5"
        aria-label={editingId === null ? 'Create size' : 'Edit size'}
      >
        <h3 className="text-base font-medium text-ink">
          {editingId === null ? 'New size' : 'Edit size'}
        </h3>
        {formError ? <Alert tone="error">{formError}</Alert> : null}
        {notice ? <Alert tone="success">{notice}</Alert> : null}

        <div className="grid gap-4 sm:grid-cols-3">
          <AdminInputField
            id="size-code"
            label="Code"
            value={form.code}
            disabled={editingId !== null}
            onChange={(event) =>
              setForm((current) => ({ ...current, code: event.target.value }))
            }
            error={errors['code']}
            hint={
              editingId !== null
                ? 'Codes are immutable.'
                : 'For example S, M, 6-7Y or OS.'
            }
          />
          <AdminInputField
            id="size-label"
            label="Label"
            value={form.label}
            onChange={(event) =>
              setForm((current) => ({ ...current, label: event.target.value }))
            }
            error={errors['label']}
          />
          <AdminInputField
            id="size-order"
            label="Display order"
            type="number"
            min={0}
            value={form.displayOrder}
            onChange={(event) =>
              setForm((current) => ({
                ...current,
                displayOrder: event.target.value,
              }))
            }
            error={errors['displayOrder']}
          />
        </div>
        <AdminCheckboxField
          id="size-active"
          label="Active (offered in shop filters and variants)"
          checked={form.isActive}
          onChange={(event) =>
            setForm((current) => ({
              ...current,
              isActive: event.target.checked,
            }))
          }
        />
        <div className="flex flex-wrap items-center gap-2">
          <button
            type="submit"
            disabled={save.isPending}
            className={adminButtonPrimary}
          >
            {save.isPending
              ? 'Saving…'
              : editingId === null
                ? 'Create size'
                : 'Save size'}
          </button>
          {editingId !== null ? (
            <button
              type="button"
              onClick={resetForm}
              className={adminButtonSecondary}
            >
              Cancel edit
            </button>
          ) : null}
          <Link
            to="/admin/products"
            className="text-sm text-ink-muted underline"
          >
            Back to products
          </Link>
        </div>
      </form>
    </section>
  );
}

export default AdminCategoriesPage;

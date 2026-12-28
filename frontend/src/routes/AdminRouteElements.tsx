import { lazy, Suspense } from 'react';

const LazyAdminShell = lazy(() => import('../components/layout/AdminShell'));
const LazyAdminDashboardPage = lazy(
  () => import('../features/admin/dashboard/AdminDashboardPage'),
);
const LazyAdminProductsPage = lazy(
  () => import('../features/admin/products/AdminProductsPage'),
);
const LazyAdminProductEditorPage = lazy(
  () => import('../features/admin/products/AdminProductEditorPage'),
);
const LazyAdminCategoriesPage = lazy(() =>
  import('../features/admin/categories/AdminCategoriesPage').then((module) => ({
    default: module.AdminCategoriesOnlyPage,
  })),
);
const LazyAdminAttributesPage = lazy(() =>
  import('../features/admin/categories/AdminCategoriesPage').then((module) => ({
    default: module.AdminAttributesPage,
  })),
);
const LazyAdminInventoryPage = lazy(
  () => import('../features/admin/inventory/AdminInventoryPage'),
);
const LazyAdminOrdersPage = lazy(
  () => import('../features/admin/orders/pages/AdminOrdersPage'),
);
const LazyAdminOrderDetailPage = lazy(
  () => import('../features/admin/orders/pages/AdminOrderDetailPage'),
);

function AdminLoading({ label }: { label: string }) {
  return (
    <div
      role="status"
      aria-live="polite"
      className="flex min-h-dvh items-center justify-center bg-offwhite px-5 text-sm text-ink-muted"
    >
      {label}
    </div>
  );
}

export function AdminShellRoute() {
  return (
    <Suspense fallback={<AdminLoading label="Loading the admin workspace…" />}>
      <LazyAdminShell />
    </Suspense>
  );
}

export function AdminDashboardRoute() {
  return (
    <Suspense fallback={<AdminLoading label="Loading the admin dashboard…" />}>
      <LazyAdminDashboardPage />
    </Suspense>
  );
}

export function AdminProductsRoute() {
  return (
    <Suspense fallback={<AdminLoading label="Loading products…" />}>
      <LazyAdminProductsPage />
    </Suspense>
  );
}

export function AdminProductEditorRoute() {
  return (
    <Suspense fallback={<AdminLoading label="Loading the product editor…" />}>
      <LazyAdminProductEditorPage />
    </Suspense>
  );
}

export function AdminCategoriesRoute() {
  return (
    <Suspense fallback={<AdminLoading label="Loading categories…" />}>
      <LazyAdminCategoriesPage />
    </Suspense>
  );
}

export function AdminAttributesRoute() {
  return (
    <Suspense fallback={<AdminLoading label="Loading colours and sizes…" />}>
      <LazyAdminAttributesPage />
    </Suspense>
  );
}

export function AdminInventoryRoute() {
  return (
    <Suspense fallback={<AdminLoading label="Loading inventory…" />}>
      <LazyAdminInventoryPage />
    </Suspense>
  );
}

export function AdminOrdersRoute() {
  return (
    <Suspense fallback={<AdminLoading label="Loading orders…" />}>
      <LazyAdminOrdersPage />
    </Suspense>
  );
}

export function AdminOrderDetailRoute() {
  return (
    <Suspense fallback={<AdminLoading label="Loading order…" />}>
      <LazyAdminOrderDetailPage />
    </Suspense>
  );
}

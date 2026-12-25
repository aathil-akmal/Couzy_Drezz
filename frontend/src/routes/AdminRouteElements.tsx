import { lazy, Suspense } from 'react';

const LazyAdminShell = lazy(() => import('../components/layout/AdminShell'));
const LazyAdminDashboardPage = lazy(
  () => import('../features/admin/dashboard/AdminDashboardPage'),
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

import { useHealth } from '../../features/catalog/hooks/useHealth';

/** Storefront API health indicator (Phase 0 walking-skeleton status). */
export function StoreHealthStatus() {
  const health = useHealth();

  if (health.isPending) {
    return (
      <div
        role="status"
        aria-live="polite"
        className="flex items-center gap-2 text-sm text-ink-muted"
      >
        <span
          aria-hidden="true"
          className="size-2.5 animate-pulse rounded-full bg-butter"
        />
        Checking the atelier…
      </div>
    );
  }

  if (health.isError) {
    return (
      <div
        role="alert"
        className="flex flex-col gap-3 sm:flex-row sm:items-center"
      >
        <div className="text-sm text-ink">
          <p className="font-medium">The atelier is briefly out of reach.</p>
          <p className="text-ink-muted">
            The service did not answer. Please try again.
          </p>
        </div>
        <button
          type="button"
          onClick={() => void health.refetch()}
          className="inline-flex min-h-touch items-center justify-center rounded-pill border border-ink bg-ink px-5 text-sm font-medium text-white transition-colors hover:bg-ink/90 disabled:opacity-60"
          disabled={health.isFetching}
        >
          {health.isFetching ? 'Retrying…' : 'Try again'}
        </button>
      </div>
    );
  }

  return (
    <div
      role="status"
      aria-live="polite"
      className="flex flex-wrap items-center gap-x-3 gap-y-1 text-sm"
    >
      <span className="inline-flex items-center gap-2 font-medium text-ink">
        <span
          aria-hidden="true"
          className="size-2.5 rounded-full bg-sage ring-4 ring-sage/40"
        />
        Service online
      </span>
      <span className="text-ink-muted">
        API {health.data.status} · v{health.data.version}
      </span>
    </div>
  );
}

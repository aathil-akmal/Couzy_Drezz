import type { ReactNode } from 'react';
import { useHealth } from '../hooks/useHealth';

function HealthStatus() {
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

export function LandingPage({
  headerAction,
}: {
  headerAction?: ReactNode;
} = {}) {
  return (
    <div className="relative flex min-h-dvh flex-col overflow-hidden bg-offwhite text-ink">
      {/* Soft pastel atmosphere */}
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

      <header className="relative mx-auto flex w-full max-w-6xl flex-wrap items-center justify-between gap-x-4 gap-y-3 px-5 py-5 sm:px-8">
        <a
          href="/"
          className="inline-flex min-h-touch items-center font-display text-xl font-semibold tracking-tight text-ink"
        >
          Couzy Drezz
        </a>
        <div className="ml-auto flex min-w-0 flex-wrap items-center justify-end gap-2 sm:gap-3">
          <span className="hidden rounded-pill border border-line bg-white/70 px-4 py-1.5 text-xs font-medium tracking-[0.18em] text-ink-muted uppercase sm:inline-flex">
            Colombo · Sri Lanka
          </span>
          {headerAction}
        </div>
      </header>

      <main className="relative mx-auto flex w-full max-w-6xl flex-1 flex-col justify-center px-5 py-12 sm:px-8 sm:py-20">
        <div className="max-w-3xl">
          <p className="inline-flex items-center gap-2 rounded-pill bg-white/80 px-3.5 py-1.5 text-xs font-medium tracking-[0.16em] text-ink-muted uppercase shadow-sm ring-1 ring-line">
            <span
              aria-hidden="true"
              className="size-1.5 rounded-full bg-blush"
            />
            Considered clothing
          </p>

          <h1 className="mt-6 font-display text-5xl leading-[0.98] font-medium tracking-tight text-balance sm:text-7xl lg:text-8xl">
            Softly made.
            <span className="block italic text-ink/80">Quietly bold.</span>
          </h1>

          <p className="mt-6 max-w-xl text-base leading-relaxed text-ink-muted sm:text-lg">
            A small wardrobe of easy silhouettes, pastel ease and everyday
            pieces — made to be worn, re-worn and loved.
          </p>
        </div>

        <div className="mt-12 flex flex-wrap gap-2 sm:mt-16" aria-hidden="true">
          <span className="h-10 w-24 rounded-pill bg-blush sm:h-12 sm:w-32" />
          <span className="h-10 w-16 rounded-pill bg-sage sm:h-12 sm:w-24" />
          <span className="h-10 w-20 rounded-pill bg-butter sm:h-12 sm:w-28" />
          <span className="h-10 w-14 rounded-pill bg-lilac sm:h-12 sm:w-20" />
        </div>
      </main>

      <footer className="relative mx-auto w-full max-w-6xl px-5 pb-8 sm:px-8">
        <div className="flex flex-col gap-4 rounded-soft border border-line bg-white/80 px-5 py-4 shadow-sm backdrop-blur-sm sm:flex-row sm:items-center sm:justify-between sm:px-6">
          <div>
            <p className="text-xs font-medium tracking-[0.16em] text-ink-subtle uppercase">
              Storefront status
            </p>
            <div className="mt-1.5">
              <HealthStatus />
            </div>
          </div>
          <p className="text-xs text-ink-subtle">
            © {new Date().getFullYear()} Couzy Drezz
          </p>
        </div>
      </footer>
    </div>
  );
}

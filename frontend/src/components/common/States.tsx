import type { ReactNode } from 'react';

interface EmptyStateProps {
  title: string;
  children?: ReactNode;
  action?: ReactNode;
}

export function EmptyState({ title, children, action }: EmptyStateProps) {
  return (
    <div className="flex flex-col items-center gap-3 rounded-soft border border-dashed border-line bg-white/80 px-5 py-10 text-center">
      <p className="font-display text-xl font-medium text-ink">{title}</p>
      {children ? (
        <p className="max-w-md text-sm leading-relaxed text-ink-muted">
          {children}
        </p>
      ) : null}
      {action}
    </div>
  );
}

interface ErrorStateProps {
  title?: string;
  message?: string;
  onRetry?: () => void;
  retrying?: boolean;
}

export function ErrorState({
  title = 'We couldn’t load this just now.',
  message = 'The catalogue did not answer. Please try again.',
  onRetry,
  retrying = false,
}: ErrorStateProps) {
  return (
    <div
      role="alert"
      className="flex flex-col items-start gap-3 rounded-soft border border-line bg-white/90 px-5 py-6 shadow-sm sm:flex-row sm:items-center sm:justify-between"
    >
      <div>
        <p className="font-medium text-ink">{title}</p>
        <p className="text-sm text-ink-muted">{message}</p>
      </div>
      {onRetry ? (
        <button
          type="button"
          onClick={onRetry}
          disabled={retrying}
          className="inline-flex min-h-touch items-center justify-center rounded-pill border border-ink bg-ink px-5 text-sm font-medium text-white transition-colors hover:bg-ink/90 disabled:opacity-60"
        >
          {retrying ? 'Retrying…' : 'Try again'}
        </button>
      ) : null}
    </div>
  );
}

export function ProductCardSkeleton() {
  return (
    <div
      aria-hidden="true"
      className="overflow-hidden rounded-soft border border-line bg-white/80"
    >
      <div className="aspect-[4/5] animate-pulse bg-offwhite" />
      <div className="flex flex-col gap-2 p-4">
        <div className="h-4 w-3/4 animate-pulse rounded-pill bg-offwhite" />
        <div className="h-3 w-1/3 animate-pulse rounded-pill bg-offwhite" />
      </div>
    </div>
  );
}

export function ProductGridSkeleton({ count = 4 }: { count?: number }) {
  return (
    <div className="grid grid-cols-2 gap-4 sm:gap-5 lg:grid-cols-4">
      {Array.from({ length: count }, (_, index) => (
        <ProductCardSkeleton key={index} />
      ))}
    </div>
  );
}

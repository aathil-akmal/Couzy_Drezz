import { Link } from 'react-router-dom';

export function NotFoundPage() {
  return (
    <div className="flex min-h-dvh flex-col items-center justify-center gap-4 bg-offwhite px-5 text-center text-ink">
      <p className="text-xs font-medium tracking-[0.16em] text-ink-muted uppercase">
        404
      </p>
      <h1 className="font-display text-4xl font-medium tracking-tight">
        We couldn’t find that page
      </h1>
      <p className="max-w-md text-sm text-ink-muted">
        The link may be outdated or the page may not exist yet.
      </p>
      <Link
        to="/"
        className="inline-flex min-h-touch items-center rounded-pill border border-ink bg-ink px-5 text-sm font-medium text-white"
      >
        Back to home
      </Link>
    </div>
  );
}

interface PaginationProps {
  page: number;
  totalPages: number;
  onPageChange: (page: number) => void;
}

export function Pagination({
  page,
  totalPages,
  onPageChange,
}: PaginationProps) {
  if (totalPages <= 1) {
    return null;
  }
  return (
    <nav
      aria-label="Pagination"
      className="flex flex-wrap items-center justify-between gap-3"
    >
      <button
        type="button"
        disabled={page <= 1}
        onClick={() => onPageChange(page - 1)}
        className="inline-flex min-h-touch items-center rounded-pill border border-line bg-white px-5 text-sm font-medium text-ink transition-colors hover:bg-offwhite disabled:opacity-50"
      >
        Previous
      </button>
      <p className="text-sm text-ink-muted" aria-current="page">
        Page {page} of {totalPages}
      </p>
      <button
        type="button"
        disabled={page >= totalPages}
        onClick={() => onPageChange(page + 1)}
        className="inline-flex min-h-touch items-center rounded-pill border border-line bg-white px-5 text-sm font-medium text-ink transition-colors hover:bg-offwhite disabled:opacity-50"
      >
        Next
      </button>
    </nav>
  );
}

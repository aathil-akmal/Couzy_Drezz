import type { RefundSummary } from '../model/types';

/** Flags shown on admin refund surfaces (timeout/unavailable, stalled, escalated). */
export function RefundFlags({ refund }: { refund: RefundSummary }) {
  if (!refund.escalated && !refund.flagged) {
    return null;
  }
  return (
    <span className="inline-flex flex-wrap gap-1">
      {refund.flagged ? (
        <span className="inline-flex items-center rounded-pill bg-blush/70 px-2.5 py-1 text-xs font-medium text-ink">
          Flagged
        </span>
      ) : null}
      {refund.escalated ? (
        <span className="inline-flex items-center rounded-pill bg-butter/80 px-2.5 py-1 text-xs font-medium text-ink">
          Escalated
        </span>
      ) : null}
    </span>
  );
}

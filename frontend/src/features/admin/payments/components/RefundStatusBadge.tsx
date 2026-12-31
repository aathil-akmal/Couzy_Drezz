import { refundStatusLabel, type RefundStatus } from '../model/types';

const toneByStatus: Record<RefundStatus, string> = {
  REQUESTED: 'bg-butter/60 text-ink',
  PROCESSING: 'bg-lilac/60 text-ink',
  MANUAL_PENDING: 'bg-butter/70 text-ink',
  COMPLETED: 'bg-sage/70 text-ink',
  FAILED: 'bg-blush/70 text-ink',
  CANCELLED: 'bg-offwhite text-ink',
};

export function RefundStatusBadge({ status }: { status: string }) {
  return (
    <span
      className={`inline-flex items-center rounded-pill px-3 py-1 text-xs font-medium ${
        toneByStatus[status as RefundStatus] ?? 'bg-offwhite text-ink'
      }`}
    >
      {refundStatusLabel(status)}
    </span>
  );
}

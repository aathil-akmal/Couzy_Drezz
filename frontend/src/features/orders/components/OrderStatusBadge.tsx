import { ORDER_STATUS_LABELS, type OrderStatus } from '../model/types';

const toneByStatus: Record<OrderStatus, string> = {
  AWAITING_PAYMENT: 'bg-butter/60 text-ink',
  PROCESSING: 'bg-lilac/60 text-ink',
  SHIPPED: 'bg-sage/50 text-ink',
  DELIVERED: 'bg-sage/70 text-ink',
  CANCELLED: 'bg-blush/60 text-ink',
};

export function OrderStatusBadge({ status }: { status: OrderStatus }) {
  return (
    <span
      className={`inline-flex items-center rounded-pill px-3 py-1 text-xs font-medium ${toneByStatus[status] ?? 'bg-offwhite text-ink'}`}
    >
      {ORDER_STATUS_LABELS[status] ?? status}
    </span>
  );
}

import { useState } from 'react';
import { Link } from 'react-router-dom';
import { EmptyState, ErrorState } from '../../../components/common/States';
import { Pagination } from '../../../components/common/Pagination';
import { Price } from '../../../components/common/Price';
import { formatDateTime } from '../../../lib/formatters';
import { useOrdersQuery } from '../hooks/useOrders';
import {
  ORDER_STATUS_LABELS,
  PAYMENT_STATUS_LABELS,
  type OrderStatus,
} from '../model/types';
import { OrderStatusBadge } from '../components/OrderStatusBadge';

export function OrdersPage() {
  const [status, setStatus] = useState('ALL');
  const [page, setPage] = useState(1);
  const orders = useOrdersQuery({ status, page, pageSize: 10 });

  return (
    <section aria-labelledby="orders-heading" className="flex flex-col gap-5">
      <div className="flex flex-wrap items-end justify-between gap-3">
        <div>
          <p className="text-xs font-medium tracking-[0.16em] text-ink-muted uppercase">
            Account
          </p>
          <h1
            id="orders-heading"
            className="mt-2 font-display text-3xl font-medium tracking-tight sm:text-4xl"
          >
            Your orders
          </h1>
          <p className="mt-2 text-sm text-ink-muted">
            Track orders, complete pending payments and view past purchases.
          </p>
        </div>
        <div className="flex flex-col gap-1">
          <label
            htmlFor="orders-status-filter"
            className="text-sm font-medium text-ink"
          >
            Status
          </label>
          <select
            id="orders-status-filter"
            value={status}
            onChange={(event) => {
              setStatus(event.target.value);
              setPage(1);
            }}
            className="min-h-touch rounded-pill border border-line bg-white px-4 text-sm text-ink"
          >
            <option value="ALL">All orders</option>
            {(Object.keys(ORDER_STATUS_LABELS) as OrderStatus[]).map(
              (value) => (
                <option key={value} value={value}>
                  {ORDER_STATUS_LABELS[value]}
                </option>
              ),
            )}
          </select>
        </div>
      </div>

      {orders.isPending ? (
        <div role="status" aria-live="polite" className="flex flex-col gap-3">
          <span className="sr-only">Loading your orders...</span>
          {Array.from({ length: 3 }, (_, index) => (
            <div
              key={index}
              aria-hidden="true"
              className="h-24 animate-pulse rounded-soft border border-line bg-white/70"
            />
          ))}
        </div>
      ) : orders.isError ? (
        <ErrorState
          title="We couldn't load your orders."
          onRetry={() => void orders.refetch()}
          retrying={orders.isFetching}
        />
      ) : orders.data.items.length === 0 ? (
        <EmptyState
          title={
            status === 'ALL' ? 'No orders yet' : 'No orders with this status'
          }
          action={
            <Link
              to="/shop"
              className="inline-flex min-h-touch items-center rounded-pill border border-ink bg-ink px-5 text-sm font-medium text-white"
            >
              Browse the shop
            </Link>
          }
        >
          When you place an order, it will appear here with its status and
          timeline.
        </EmptyState>
      ) : (
        <>
          <ul className="flex flex-col gap-3">
            {orders.data.items.map((order) => (
              <li
                key={order.orderNumber}
                className="rounded-soft border border-line bg-white/90 p-4 shadow-sm"
              >
                <div className="flex flex-wrap items-start justify-between gap-3">
                  <div className="flex flex-col gap-1">
                    <Link
                      to={`/account/orders/${encodeURIComponent(order.orderNumber)}`}
                      className="inline-flex min-h-touch items-center font-medium text-ink underline decoration-line underline-offset-4 hover:decoration-ink"
                    >
                      {order.orderNumber}
                    </Link>
                    <p className="text-sm text-ink-muted">
                      Placed {formatDateTime(order.placedAt)} -{' '}
                      {order.totalQuantity}{' '}
                      {order.totalQuantity === 1 ? 'item' : 'items'} -{' '}
                      {order.paymentMethod === 'COD'
                        ? 'Cash on delivery'
                        : 'Online payment'}
                    </p>
                  </div>
                  <div className="flex flex-col items-start gap-1 sm:items-end">
                    <OrderStatusBadge status={order.status} />
                    <Price
                      amount={order.grandTotal}
                      currency={order.currency}
                      className="text-sm font-medium"
                    />
                    {order.paymentStatus ? (
                      <span className="text-xs text-ink-muted">
                        Payment: {PAYMENT_STATUS_LABELS[order.paymentStatus]}
                      </span>
                    ) : null}
                  </div>
                </div>
              </li>
            ))}
          </ul>
          <Pagination
            page={orders.data.page}
            totalPages={orders.data.totalPages}
            onPageChange={setPage}
          />
        </>
      )}
    </section>
  );
}

export default OrdersPage;

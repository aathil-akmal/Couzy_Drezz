import { useState, type FormEvent } from 'react';
import { Link } from 'react-router-dom';
import { Pagination } from '../../../../components/common/Pagination';
import { Price } from '../../../../components/common/Price';
import { EmptyState, ErrorState } from '../../../../components/common/States';
import { Alert } from '../../../../components/ui/Alert';
import { formatDateTime } from '../../../../lib/formatters';
import { messageForProblem, problemFromError } from '../../../../lib/errors';
import {
  AdminInputField,
  AdminSelectField,
  adminButtonPrimary,
  adminButtonSecondary,
} from '../../components/AdminFields';
import {
  ORDER_STATUS_LABELS,
  type OrderStatus,
} from '../../../orders/model/types';
import { OrderStatusBadge } from '../../../orders/components/OrderStatusBadge';
import { useAdminOrders } from '../hooks/useAdminOrders';
import type { AdminOrderListParams } from '../model/types';

type FilterState = {
  status: string;
  paymentMethod: string;
  sort: string;
  q: string;
  from: string;
  to: string;
};

const DEFAULT_FILTERS: FilterState = {
  status: 'PROCESSING',
  paymentMethod: 'ALL',
  sort: 'oldest',
  q: '',
  from: '',
  to: '',
};

function toParams(filters: FilterState, page: number): AdminOrderListParams {
  return {
    status: filters.status || 'PROCESSING',
    paymentMethod:
      filters.paymentMethod && filters.paymentMethod !== 'ALL'
        ? filters.paymentMethod
        : undefined,
    sort: filters.sort || 'oldest',
    q: filters.q.trim() || undefined,
    from: filters.from || undefined,
    to: filters.to || undefined,
    page,
    pageSize: 20,
  };
}

/**
 * Read-only admin order queue (Section 7.14). Defaults to PROCESSING orders
 * oldest-first per Section 10.6; shipping and delivery actions arrive in
 * Phase 4.
 */
export function AdminOrdersPage() {
  const [draft, setDraft] = useState<FilterState>(DEFAULT_FILTERS);
  const [applied, setApplied] = useState<FilterState>(DEFAULT_FILTERS);
  const [page, setPage] = useState(1);
  const orders = useAdminOrders(toParams(applied, page));

  const applyFilters = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    setApplied(draft);
    setPage(1);
  };

  const clearFilters = () => {
    setDraft(DEFAULT_FILTERS);
    setApplied(DEFAULT_FILTERS);
    setPage(1);
  };

  const update = <K extends keyof FilterState>(key: K, value: FilterState[K]) =>
    setDraft((current) => ({ ...current, [key]: value }));

  return (
    <div className="flex flex-col gap-6">
      <div>
        <p className="text-xs font-medium tracking-[0.16em] text-ink-muted uppercase">
          Orders
        </p>
        <h1 className="mt-2 font-display text-3xl font-medium tracking-tight sm:text-4xl">
          Order queue
        </h1>
        <p className="mt-2 text-sm text-ink-muted">
          Read-only order queue with customer, payment and stock details.
          Shipping, delivery and administrative cancellation arrive in Phase 4.
        </p>
      </div>

      <form
        onSubmit={applyFilters}
        aria-label="Order filters"
        className="flex flex-col gap-3 rounded-soft border border-line bg-white/85 p-4 shadow-sm"
      >
        <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
          <AdminInputField
            id="admin-orders-search"
            label="Search"
            value={draft.q}
            onChange={(event) => update('q', event.target.value)}
            placeholder="Order number or customer email"
          />
          <AdminSelectField
            id="admin-orders-status"
            label="Status"
            value={draft.status}
            onChange={(event) => update('status', event.target.value)}
          >
            <option value="ALL">All statuses</option>
            {(Object.keys(ORDER_STATUS_LABELS) as OrderStatus[]).map(
              (status) => (
                <option key={status} value={status}>
                  {ORDER_STATUS_LABELS[status]}
                </option>
              ),
            )}
          </AdminSelectField>
          <AdminSelectField
            id="admin-orders-payment-method"
            label="Payment method"
            value={draft.paymentMethod}
            onChange={(event) => update('paymentMethod', event.target.value)}
          >
            <option value="ALL">All methods</option>
            <option value="COD">Cash on delivery</option>
            <option value="ONLINE">Online payment</option>
          </AdminSelectField>
          <AdminSelectField
            id="admin-orders-sort"
            label="Sort"
            value={draft.sort}
            onChange={(event) => update('sort', event.target.value)}
          >
            <option value="oldest">Oldest first</option>
            <option value="newest">Newest first</option>
            <option value="total_desc">Highest total</option>
          </AdminSelectField>
          <AdminInputField
            id="admin-orders-from"
            label="Placed from"
            type="date"
            value={draft.from}
            onChange={(event) => update('from', event.target.value)}
          />
          <AdminInputField
            id="admin-orders-to"
            label="Placed to"
            type="date"
            value={draft.to}
            onChange={(event) => update('to', event.target.value)}
          />
        </div>
        <div className="flex flex-wrap gap-2">
          <button type="submit" className={adminButtonPrimary}>
            Apply filters
          </button>
          <button
            type="button"
            onClick={clearFilters}
            className={adminButtonSecondary}
          >
            Reset to default queue
          </button>
        </div>
      </form>

      {orders.isPending ? (
        <div role="status" aria-live="polite" className="flex flex-col gap-3">
          <span className="sr-only">Loading orders...</span>
          {Array.from({ length: 3 }, (_, index) => (
            <div
              key={index}
              aria-hidden="true"
              className="h-20 animate-pulse rounded-soft border border-line bg-white/70"
            />
          ))}
        </div>
      ) : orders.isError ? (
        <div className="flex flex-col gap-3">
          <Alert tone="error">
            {messageForProblem(problemFromError(orders.error))}
          </Alert>
          <ErrorState
            title="We couldn't load the order queue."
            onRetry={() => void orders.refetch()}
            retrying={orders.isFetching}
          />
        </div>
      ) : orders.data.items.length === 0 ? (
        <EmptyState
          title="No orders match these filters"
          action={
            <button
              type="button"
              onClick={clearFilters}
              className={adminButtonSecondary}
            >
              Reset to default queue
            </button>
          }
        >
          Try another status, date range or search term.
        </EmptyState>
      ) : (
        <>
          <div className="overflow-x-auto rounded-soft border border-line bg-white/85 shadow-sm">
            <table className="w-full min-w-[860px] text-left text-sm">
              <thead className="border-b border-line bg-offwhite/70 text-xs tracking-[0.12em] text-ink-muted uppercase">
                <tr>
                  <th scope="col" className="px-4 py-3">
                    Order
                  </th>
                  <th scope="col" className="px-4 py-3">
                    Customer
                  </th>
                  <th scope="col" className="px-4 py-3">
                    Placed
                  </th>
                  <th scope="col" className="px-4 py-3">
                    Items
                  </th>
                  <th scope="col" className="px-4 py-3">
                    Total
                  </th>
                  <th scope="col" className="px-4 py-3">
                    Payment
                  </th>
                  <th scope="col" className="px-4 py-3">
                    Status
                  </th>
                </tr>
              </thead>
              <tbody className="divide-y divide-line">
                {orders.data.items.map((order) => (
                  <tr key={order.orderNumber}>
                    <td className="px-4 py-3">
                      <Link
                        to={`/admin/orders/${encodeURIComponent(order.orderNumber)}`}
                        className="inline-flex min-h-touch items-center font-medium text-ink underline decoration-line underline-offset-4 hover:decoration-ink"
                      >
                        {order.orderNumber}
                      </Link>
                    </td>
                    <td className="px-4 py-3">
                      <p className="text-ink">
                        {order.customerName || 'Customer'}
                      </p>
                      <p className="text-xs text-ink-muted">
                        {order.customerEmail ?? `User ${order.userId}`}
                      </p>
                    </td>
                    <td className="px-4 py-3 text-ink-muted">
                      {formatDateTime(order.placedAt)}
                    </td>
                    <td className="px-4 py-3">{order.totalQuantity}</td>
                    <td className="px-4 py-3">
                      <Price
                        amount={order.grandTotal}
                        currency={order.currency}
                        className="font-medium"
                      />
                    </td>
                    <td className="px-4 py-3">
                      {order.paymentMethod === 'COD'
                        ? 'Cash on delivery'
                        : 'Online payment'}
                    </td>
                    <td className="px-4 py-3">
                      <OrderStatusBadge status={order.status} />
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          <Pagination
            page={orders.data.page}
            totalPages={orders.data.totalPages}
            onPageChange={setPage}
          />
        </>
      )}
    </div>
  );
}

export default AdminOrdersPage;

import { useState, type FormEvent } from 'react';
import { Link } from 'react-router-dom';
import { Pagination } from '../../../../components/common/Pagination';
import { Price } from '../../../../components/common/Price';
import { EmptyState, ErrorState } from '../../../../components/common/States';
import { Alert } from '../../../../components/ui/Alert';
import { formatDateTime } from '../../../../lib/formatters';
import { messageForProblem, problemFromError } from '../../../../lib/errors';
import {
  AdminCheckboxField,
  AdminInputField,
  AdminSelectField,
  adminButtonPrimary,
  adminButtonSecondary,
} from '../../components/AdminFields';
import { PAYMENT_STATUS_LABELS } from '../../../orders/model/types';
import { useAdminPayments } from '../hooks/useAdminPayments';
import {
  PAYMENT_STATUS_OPTIONS,
  type AdminPaymentListParams,
} from '../model/types';

type FilterState = {
  q: string;
  status: string;
  provider: string;
  from: string;
  to: string;
  stuck: boolean;
  refundPending: boolean;
};

const DEFAULT_FILTERS: FilterState = {
  q: '',
  status: 'ALL',
  provider: '',
  from: '',
  to: '',
  stuck: false,
  refundPending: false,
};

function toParams(filters: FilterState, page: number): AdminPaymentListParams {
  return {
    q: filters.q.trim() || undefined,
    status:
      filters.status && filters.status !== 'ALL' ? filters.status : undefined,
    provider: filters.provider.trim() || undefined,
    from: filters.from || undefined,
    to: filters.to || undefined,
    stuck: filters.stuck ? true : undefined,
    refundPending: filters.refundPending ? true : undefined,
    page,
    pageSize: 20,
  };
}

/** Admin payment monitoring list (Sections 7.15 and 9.8). */
export function AdminPaymentsPage() {
  const [draft, setDraft] = useState<FilterState>(DEFAULT_FILTERS);
  const [applied, setApplied] = useState<FilterState>(DEFAULT_FILTERS);
  const [page, setPage] = useState(1);
  const payments = useAdminPayments(toParams(applied, page));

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
          Payments
        </p>
        <h1 className="mt-2 font-display text-3xl font-medium tracking-tight sm:text-4xl">
          Payment monitoring
        </h1>
        <p className="mt-2 max-w-2xl text-sm text-ink-muted">
          Track payment attempts, flagged stuck or refund-pending payments and
          open a payment to inspect webhook events and start refunds.
        </p>
      </div>

      <form
        onSubmit={applyFilters}
        aria-label="Payment filters"
        className="flex flex-col gap-3 rounded-soft border border-line bg-white/85 p-4 shadow-sm"
      >
        <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
          <AdminInputField
            id="admin-payments-search"
            label="Search"
            value={draft.q}
            onChange={(event) => update('q', event.target.value)}
            placeholder="Provider reference or order number"
          />
          <AdminSelectField
            id="admin-payments-status"
            label="Status"
            value={draft.status}
            onChange={(event) => update('status', event.target.value)}
          >
            <option value="ALL">All statuses</option>
            {PAYMENT_STATUS_OPTIONS.map((status) => (
              <option key={status} value={status}>
                {PAYMENT_STATUS_LABELS[status]}
              </option>
            ))}
          </AdminSelectField>
          <AdminInputField
            id="admin-payments-provider"
            label="Provider"
            value={draft.provider}
            onChange={(event) => update('provider', event.target.value)}
            placeholder="FAKE or COD"
          />
          <AdminInputField
            id="admin-payments-from"
            label="Created from"
            type="date"
            value={draft.from}
            onChange={(event) => update('from', event.target.value)}
          />
          <AdminInputField
            id="admin-payments-to"
            label="Created to"
            type="date"
            value={draft.to}
            onChange={(event) => update('to', event.target.value)}
          />
          <div className="flex flex-col justify-center gap-1 sm:pt-5">
            <AdminCheckboxField
              id="admin-payments-stuck"
              label="Stuck only"
              checked={draft.stuck}
              onChange={(event) => update('stuck', event.target.checked)}
            />
            <AdminCheckboxField
              id="admin-payments-refund-pending"
              label="Refund pending only"
              checked={draft.refundPending}
              onChange={(event) =>
                update('refundPending', event.target.checked)
              }
            />
          </div>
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
            Clear filters
          </button>
        </div>
      </form>

      {payments.isPending ? (
        <div role="status" aria-live="polite" className="flex flex-col gap-3">
          <span className="sr-only">Loading payments...</span>
          {Array.from({ length: 3 }, (_, index) => (
            <div
              key={index}
              aria-hidden="true"
              className="h-20 animate-pulse rounded-soft border border-line bg-white/70"
            />
          ))}
        </div>
      ) : payments.isError ? (
        <div className="flex flex-col gap-3">
          <Alert tone="error">
            {messageForProblem(problemFromError(payments.error))}
          </Alert>
          <ErrorState
            title="We couldn't load payments."
            onRetry={() => void payments.refetch()}
            retrying={payments.isFetching}
          />
        </div>
      ) : payments.data.items.length === 0 ? (
        <EmptyState
          title="No payments match these filters"
          action={
            <button
              type="button"
              onClick={clearFilters}
              className={adminButtonSecondary}
            >
              Clear filters
            </button>
          }
        >
          Try another status, date range or search term.
        </EmptyState>
      ) : (
        <>
          <div className="overflow-x-auto rounded-soft border border-line bg-white/85 shadow-sm">
            <table className="w-full min-w-[980px] text-left text-sm">
              <thead className="border-b border-line bg-offwhite/70 text-xs tracking-[0.12em] text-ink-muted uppercase">
                <tr>
                  <th scope="col" className="px-4 py-3">
                    Payment
                  </th>
                  <th scope="col" className="px-4 py-3">
                    Order
                  </th>
                  <th scope="col" className="px-4 py-3">
                    Customer
                  </th>
                  <th scope="col" className="px-4 py-3">
                    Provider
                  </th>
                  <th scope="col" className="px-4 py-3">
                    Amount
                  </th>
                  <th scope="col" className="px-4 py-3">
                    Status
                  </th>
                  <th scope="col" className="px-4 py-3">
                    Created
                  </th>
                </tr>
              </thead>
              <tbody className="divide-y divide-line">
                {payments.data.items.map((payment) => (
                  <tr key={payment.id}>
                    <td className="px-4 py-3">
                      <Link
                        to={`/admin/payments/${payment.id}`}
                        aria-label={`View payment #${payment.id}`}
                        className="inline-flex min-h-touch items-center font-medium text-ink underline decoration-line underline-offset-4 hover:decoration-ink"
                      >
                        #{payment.id}
                      </Link>
                      <p className="text-xs break-all text-ink-muted">
                        {payment.providerReference ?? 'No provider reference'}
                      </p>
                    </td>
                    <td className="px-4 py-3">
                      {payment.orderNumber ? (
                        <Link
                          to={`/admin/orders/${encodeURIComponent(payment.orderNumber)}`}
                          className="inline-flex min-h-touch items-center font-medium text-ink underline decoration-line underline-offset-4 hover:decoration-ink"
                        >
                          {payment.orderNumber}
                        </Link>
                      ) : (
                        `Order #${payment.orderId}`
                      )}
                    </td>
                    <td className="px-4 py-3 text-ink-muted">
                      {payment.customerEmail ?? '—'}
                    </td>
                    <td className="px-4 py-3">
                      <p>{payment.provider}</p>
                      {payment.methodDetail ? (
                        <p className="text-xs text-ink-muted">
                          {payment.methodDetail}
                        </p>
                      ) : null}
                    </td>
                    <td className="px-4 py-3">
                      <Price
                        amount={payment.amount}
                        currency={payment.currency}
                        className="font-medium"
                      />
                    </td>
                    <td className="px-4 py-3">
                      <div className="flex flex-wrap items-center gap-1.5">
                        <span className="inline-flex rounded-pill bg-offwhite px-2.5 py-1 text-xs font-medium text-ink">
                          {PAYMENT_STATUS_LABELS[
                            payment.status as keyof typeof PAYMENT_STATUS_LABELS
                          ] ?? payment.status}
                        </span>
                        {payment.stuck ? (
                          <span className="inline-flex rounded-pill bg-blush/70 px-2.5 py-1 text-xs font-medium text-ink">
                            Stuck
                          </span>
                        ) : null}
                        {payment.refundPending ? (
                          <span className="inline-flex rounded-pill bg-butter/80 px-2.5 py-1 text-xs font-medium text-ink">
                            Refund pending
                          </span>
                        ) : null}
                        {payment.chargeback ? (
                          <span className="inline-flex rounded-pill bg-blush/70 px-2.5 py-1 text-xs font-medium text-ink">
                            Chargeback
                          </span>
                        ) : null}
                      </div>
                    </td>
                    <td className="px-4 py-3 text-xs text-ink-muted">
                      {formatDateTime(payment.createdAt)}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          <Pagination
            page={payments.data.page}
            totalPages={payments.data.totalPages}
            onPageChange={setPage}
          />
        </>
      )}
    </div>
  );
}

export default AdminPaymentsPage;

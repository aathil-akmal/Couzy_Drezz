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
import { RefundFlags } from '../components/RefundFlags';
import { RefundStatusBadge } from '../components/RefundStatusBadge';
import { useAdminRefunds } from '../hooks/useAdminPayments';
import {
  REFUND_STATUS_OPTIONS,
  refundModeLabel,
  refundOriginLabel,
  refundStatusLabel,
  type AdminRefundListParams,
} from '../model/types';

type FilterState = {
  status: string;
  mode: string;
  from: string;
  to: string;
};

const DEFAULT_FILTERS: FilterState = {
  status: 'ALL',
  mode: 'ALL',
  from: '',
  to: '',
};

function toParams(filters: FilterState, page: number): AdminRefundListParams {
  return {
    status:
      filters.status && filters.status !== 'ALL' ? filters.status : undefined,
    mode: filters.mode && filters.mode !== 'ALL' ? filters.mode : undefined,
    from: filters.from || undefined,
    to: filters.to || undefined,
    page,
    pageSize: 20,
  };
}

/** Admin refund list (Section 7.15). */
export function AdminRefundsPage() {
  const [draft, setDraft] = useState<FilterState>(DEFAULT_FILTERS);
  const [applied, setApplied] = useState<FilterState>(DEFAULT_FILTERS);
  const [page, setPage] = useState(1);
  const refunds = useAdminRefunds(toParams(applied, page));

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
          Refunds
        </p>
        <h1 className="mt-2 font-display text-3xl font-medium tracking-tight sm:text-4xl">
          Refund records
        </h1>
        <p className="mt-2 max-w-2xl text-sm text-ink-muted">
          Follow gateway and manual refunds. Flagged or escalated refunds need a
          manual check and confirmation.
        </p>
      </div>

      <form
        onSubmit={applyFilters}
        aria-label="Refund filters"
        className="flex flex-col gap-3 rounded-soft border border-line bg-white/85 p-4 shadow-sm"
      >
        <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-4">
          <AdminSelectField
            id="admin-refunds-status"
            label="Status"
            value={draft.status}
            onChange={(event) => update('status', event.target.value)}
          >
            <option value="ALL">All statuses</option>
            {REFUND_STATUS_OPTIONS.map((status) => (
              <option key={status} value={status}>
                {refundStatusLabel(status)}
              </option>
            ))}
          </AdminSelectField>
          <AdminSelectField
            id="admin-refunds-mode"
            label="Mode"
            value={draft.mode}
            onChange={(event) => update('mode', event.target.value)}
          >
            <option value="ALL">All modes</option>
            <option value="API">Gateway API</option>
            <option value="MANUAL">Manual</option>
          </AdminSelectField>
          <AdminInputField
            id="admin-refunds-from"
            label="Created from"
            type="date"
            value={draft.from}
            onChange={(event) => update('from', event.target.value)}
          />
          <AdminInputField
            id="admin-refunds-to"
            label="Created to"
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
            Clear filters
          </button>
        </div>
      </form>

      {refunds.isPending ? (
        <div role="status" aria-live="polite" className="flex flex-col gap-3">
          <span className="sr-only">Loading refunds...</span>
          {Array.from({ length: 3 }, (_, index) => (
            <div
              key={index}
              aria-hidden="true"
              className="h-20 animate-pulse rounded-soft border border-line bg-white/70"
            />
          ))}
        </div>
      ) : refunds.isError ? (
        <div className="flex flex-col gap-3">
          <Alert tone="error">
            {messageForProblem(problemFromError(refunds.error))}
          </Alert>
          <ErrorState
            title="We couldn't load refunds."
            onRetry={() => void refunds.refetch()}
            retrying={refunds.isFetching}
          />
        </div>
      ) : refunds.data.items.length === 0 ? (
        <EmptyState
          title="No refunds match these filters"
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
          Try another status, mode or date range.
        </EmptyState>
      ) : (
        <>
          <div className="overflow-x-auto rounded-soft border border-line bg-white/85 shadow-sm">
            <table className="w-full min-w-[920px] text-left text-sm">
              <thead className="border-b border-line bg-offwhite/70 text-xs tracking-[0.12em] text-ink-muted uppercase">
                <tr>
                  <th scope="col" className="px-4 py-3">
                    Refund
                  </th>
                  <th scope="col" className="px-4 py-3">
                    Payment
                  </th>
                  <th scope="col" className="px-4 py-3">
                    Amount
                  </th>
                  <th scope="col" className="px-4 py-3">
                    Mode
                  </th>
                  <th scope="col" className="px-4 py-3">
                    Origin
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
                {refunds.data.items.map((refund) => (
                  <tr key={refund.id}>
                    <td className="px-4 py-3">
                      <Link
                        to={`/admin/refunds/${refund.id}`}
                        aria-label={`View refund #${refund.id}`}
                        className="inline-flex min-h-touch items-center font-medium text-ink underline decoration-line underline-offset-4 hover:decoration-ink"
                      >
                        #{refund.id}
                      </Link>
                      <p className="max-w-[220px] truncate text-xs text-ink-muted">
                        {refund.reason}
                      </p>
                    </td>
                    <td className="px-4 py-3">
                      <Link
                        to={`/admin/payments/${refund.paymentId}`}
                        className="inline-flex min-h-touch items-center font-medium text-ink underline decoration-line underline-offset-4 hover:decoration-ink"
                      >
                        #{refund.paymentId}
                      </Link>
                      <p className="text-xs break-all text-ink-muted">
                        {refund.paymentProviderReference ??
                          refund.paymentProvider ??
                          '—'}
                      </p>
                    </td>
                    <td className="px-4 py-3">
                      <Price
                        amount={refund.amount}
                        currency={refund.currency}
                        className="font-medium"
                      />
                    </td>
                    <td className="px-4 py-3">
                      {refundModeLabel(refund.mode)}
                    </td>
                    <td className="px-4 py-3">
                      {refundOriginLabel(refund.origin)}
                    </td>
                    <td className="px-4 py-3">
                      <div className="flex flex-wrap items-center gap-1.5">
                        <RefundStatusBadge status={refund.status} />
                        <RefundFlags refund={refund} />
                      </div>
                    </td>
                    <td className="px-4 py-3 text-xs text-ink-muted">
                      {formatDateTime(refund.createdAt)}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          <Pagination
            page={refunds.data.page}
            totalPages={refunds.data.totalPages}
            onPageChange={setPage}
          />
        </>
      )}
    </div>
  );
}

export default AdminRefundsPage;

import { useState, type FormEvent } from 'react';
import { Link, useParams } from 'react-router-dom';
import { Price } from '../../../../components/common/Price';
import { EmptyState, ErrorState } from '../../../../components/common/States';
import { Alert } from '../../../../components/ui/Alert';
import { formatDateTime } from '../../../../lib/formatters';
import { messageForProblem, problemFromError } from '../../../../lib/errors';
import { AdminModal } from '../../components/AdminModal';
import {
  AdminTextAreaField,
  adminButtonDanger,
  adminButtonPrimary,
  adminButtonSecondary,
} from '../../components/AdminFields';
import {
  ORDER_STATUS_LABELS,
  PAYMENT_METHOD_LABELS,
  PAYMENT_STATUS_LABELS,
  type OrderStatus,
} from '../../../orders/model/types';
import { OrderStatusBadge } from '../../../orders/components/OrderStatusBadge';
import { FakeGatewayControlsPanel } from '../components/FakeGatewayControlsPanel';
import { RefundFlags } from '../components/RefundFlags';
import { RefundStatusBadge } from '../components/RefundStatusBadge';
import {
  useAdminRefund,
  useCancelRefund,
  useConfirmRefund,
} from '../hooks/useAdminPayments';
import {
  refundModeLabel,
  refundOriginLabel,
  refundStatusLabel,
  type RefundSummary,
} from '../model/types';

function paymentStatusLabel(value: string): string {
  return (
    PAYMENT_STATUS_LABELS[value as keyof typeof PAYMENT_STATUS_LABELS] ?? value
  );
}

/** Admin refund detail with confirm/cancel actions and history (Section 7.15). */
export function AdminRefundDetailPage() {
  const { refundId } = useParams<{ refundId: string }>();
  const parsedId = Number(refundId);
  const validId = Number.isInteger(parsedId) && parsedId > 0;
  const query = useAdminRefund(validId ? parsedId : undefined);
  const [dialog, setDialog] = useState<'confirm' | 'cancel' | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  if (!validId) {
    return (
      <div className="flex flex-col gap-4">
        <Link
          to="/admin/refunds"
          className="inline-flex min-h-touch items-center self-start text-sm font-medium text-ink-muted underline decoration-line underline-offset-4 hover:text-ink"
        >
          Back to refunds
        </Link>
        <ErrorState
          title="Refund not found."
          message="The refund id in the address is not valid."
        />
      </div>
    );
  }

  if (query.isPending) {
    return (
      <div role="status" aria-live="polite" className="flex flex-col gap-3">
        <span className="sr-only">Loading refund...</span>
        <div
          aria-hidden="true"
          className="h-28 animate-pulse rounded-soft border border-line bg-white/70"
        />
        <div
          aria-hidden="true"
          className="h-56 animate-pulse rounded-soft border border-line bg-white/70"
        />
      </div>
    );
  }

  if (query.isError || !query.data) {
    return (
      <div className="flex flex-col gap-4">
        <Link
          to="/admin/refunds"
          className="inline-flex min-h-touch items-center self-start text-sm font-medium text-ink-muted underline decoration-line underline-offset-4 hover:text-ink"
        >
          Back to refunds
        </Link>
        <ErrorState
          title="We couldn't load this refund."
          message={messageForProblem(
            problemFromError(query.error),
            'The refund may not exist.',
          )}
          onRetry={() => void query.refetch()}
          retrying={query.isFetching}
        />
      </div>
    );
  }

  const data = query.data;
  const refund = data.refund;
  const order = data.order;
  const canConfirm =
    refund.status === 'MANUAL_PENDING' ||
    (refund.mode === 'API' && refund.status === 'PROCESSING');
  const canCancel =
    refund.status === 'REQUESTED' || refund.status === 'MANUAL_PENDING';

  return (
    <div className="flex flex-col gap-6">
      <div>
        <Link
          to="/admin/refunds"
          className="inline-flex min-h-touch items-center text-sm font-medium text-ink-muted underline decoration-line underline-offset-4 hover:text-ink"
        >
          Back to refunds
        </Link>
        <div className="mt-2 flex flex-wrap items-center gap-2">
          <h1 className="font-display text-3xl font-medium tracking-tight sm:text-4xl">
            Refund #{refund.id}
          </h1>
          <RefundStatusBadge status={refund.status} />
          <RefundFlags refund={refund} />
        </div>
        <p className="mt-2 text-sm text-ink-muted">
          {refundModeLabel(refund.mode)} - {refundOriginLabel(refund.origin)} -
          Created {formatDateTime(refund.createdAt)}
        </p>
      </div>

      {notice ? <Alert tone="success">{notice}</Alert> : null}

      <section
        aria-labelledby="admin-refund-actions-heading"
        className="flex flex-col gap-3 rounded-soft border border-line bg-white/85 p-5 shadow-sm"
      >
        <h2
          id="admin-refund-actions-heading"
          className="font-display text-xl font-medium"
        >
          Refund actions
        </h2>
        {canConfirm || canCancel ? (
          <>
            {refund.flagged || refund.escalated ? (
              <Alert tone="info">
                {refund.flagged
                  ? 'This refund is flagged because a gateway attempt timed out, was unavailable, or has not been picked up yet. Confirm only after checking the gateway or bank.'
                  : 'This refund is escalated because it has been pending beyond the follow-up threshold.'}
              </Alert>
            ) : null}
            <div className="flex flex-wrap gap-2">
              {canConfirm ? (
                <button
                  type="button"
                  onClick={() => {
                    setNotice(null);
                    setDialog('confirm');
                  }}
                  className={adminButtonPrimary}
                >
                  Confirm refund
                </button>
              ) : null}
              {canCancel ? (
                <button
                  type="button"
                  onClick={() => {
                    setNotice(null);
                    setDialog('cancel');
                  }}
                  className={adminButtonDanger}
                >
                  Cancel refund
                </button>
              ) : null}
            </div>
            <p className="text-xs text-ink-muted">
              {canConfirm
                ? 'Confirming marks the refund completed and the payment refunded. Only do this once the money has gone back.'
                : 'Cancelling withdraws the refund request and returns the payment to PAID.'}
            </p>
          </>
        ) : (
          <p className="text-sm text-ink-muted">
            {refund.status === 'COMPLETED'
              ? 'This refund is completed. No further actions are available.'
              : refund.status === 'FAILED'
                ? 'This refund attempt failed. The payment is PAID again; retry from the payment detail page with a new refund request.'
                : 'This refund is closed. No further actions are available.'}
          </p>
        )}
      </section>

      <FakeGatewayControlsPanel
        provider={data.payment.provider}
        providerReference={
          data.payment.providerReference ?? refund.paymentProviderReference
        }
      />

      <div className="grid gap-5 lg:grid-cols-2 lg:items-start">
        <section
          aria-labelledby="admin-refund-summary-heading"
          className="flex flex-col gap-3 rounded-soft border border-line bg-white/85 p-5 shadow-sm"
        >
          <h2
            id="admin-refund-summary-heading"
            className="font-display text-xl font-medium"
          >
            Refund details
          </h2>
          <dl className="grid gap-3 text-sm sm:grid-cols-2">
            <div>
              <dt className="text-ink-muted">Amount</dt>
              <dd className="font-medium text-ink">
                <Price amount={refund.amount} currency={refund.currency} />
              </dd>
            </div>
            <div>
              <dt className="text-ink-muted">Status</dt>
              <dd className="font-medium text-ink">
                {refundStatusLabel(refund.status)}
              </dd>
            </div>
            <div>
              <dt className="text-ink-muted">Mode</dt>
              <dd className="font-medium text-ink">
                {refundModeLabel(refund.mode)}
              </dd>
            </div>
            <div>
              <dt className="text-ink-muted">Origin</dt>
              <dd className="font-medium text-ink">
                {refundOriginLabel(refund.origin)}
              </dd>
            </div>
            <div>
              <dt className="text-ink-muted">Provider reference</dt>
              <dd className="font-medium break-all text-ink">
                {refund.providerReference ?? '—'}
              </dd>
            </div>
            <div>
              <dt className="text-ink-muted">Provider status</dt>
              <dd className="font-medium text-ink">
                {refund.providerStatus ?? '—'}
              </dd>
            </div>
            <div className="sm:col-span-2">
              <dt className="text-ink-muted">Reason</dt>
              <dd className="font-medium text-ink">{refund.reason}</dd>
            </div>
            {refund.note ? (
              <div className="sm:col-span-2">
                <dt className="text-ink-muted">Note</dt>
                <dd className="font-medium text-ink">{refund.note}</dd>
              </div>
            ) : null}
            <div>
              <dt className="text-ink-muted">Requested by</dt>
              <dd className="font-medium text-ink">
                {refund.requestedByUserId !== null
                  ? `User #${refund.requestedByUserId}`
                  : 'System'}
              </dd>
            </div>
            <div>
              <dt className="text-ink-muted">Confirmed by</dt>
              <dd className="font-medium text-ink">
                {refund.confirmedByUserId !== null
                  ? `User #${refund.confirmedByUserId}`
                  : 'Not confirmed'}
              </dd>
            </div>
            <div>
              <dt className="text-ink-muted">Confirmed at</dt>
              <dd className="font-medium text-ink">
                {refund.confirmedAt
                  ? formatDateTime(refund.confirmedAt)
                  : 'Not confirmed'}
              </dd>
            </div>
            <div>
              <dt className="text-ink-muted">Updated</dt>
              <dd className="font-medium text-ink">
                {formatDateTime(refund.updatedAt)}
              </dd>
            </div>
          </dl>
        </section>

        <div className="flex flex-col gap-5">
          <section
            aria-labelledby="admin-refund-payment-heading"
            className="flex flex-col gap-2 rounded-soft border border-line bg-white/85 p-5 shadow-sm"
          >
            <h2
              id="admin-refund-payment-heading"
              className="font-display text-xl font-medium"
            >
              Payment
            </h2>
            <div className="flex flex-wrap items-center gap-2 text-sm">
              <Link
                to={`/admin/payments/${data.payment.id}`}
                className="inline-flex min-h-touch items-center font-medium text-ink underline decoration-line underline-offset-4 hover:decoration-ink"
              >
                Payment #{data.payment.id}
              </Link>
              <span className="inline-flex rounded-pill bg-offwhite px-2.5 py-1 text-xs font-medium text-ink">
                {paymentStatusLabel(data.payment.status)}
              </span>
            </div>
            <p className="text-sm text-ink-muted">
              {data.payment.provider}
              {data.payment.providerReference
                ? ` - ${data.payment.providerReference}`
                : ''}
            </p>
            <p className="text-sm text-ink-muted">
              <Price
                amount={data.payment.amount}
                currency={data.payment.currency}
              />
              {data.payment.paidAt
                ? ` - Paid ${formatDateTime(data.payment.paidAt)}`
                : ''}
              {data.payment.refundedAt
                ? ` - Refunded ${formatDateTime(data.payment.refundedAt)}`
                : ''}
            </p>
          </section>

          {order ? (
            <section
              aria-labelledby="admin-refund-order-heading"
              className="flex flex-col gap-2 rounded-soft border border-line bg-white/85 p-5 shadow-sm"
            >
              <h2
                id="admin-refund-order-heading"
                className="font-display text-xl font-medium"
              >
                Linked order
              </h2>
              <div className="flex flex-wrap items-center gap-2">
                <Link
                  to={`/admin/orders/${encodeURIComponent(order.orderNumber)}`}
                  className="inline-flex min-h-touch items-center font-medium text-ink underline decoration-line underline-offset-4 hover:decoration-ink"
                >
                  {order.orderNumber}
                </Link>
                <OrderStatusBadge status={order.status as OrderStatus} />
              </div>
              <p className="text-sm text-ink-muted">
                {[
                  order.customerName || 'Customer',
                  order.customerEmail,
                  ORDER_STATUS_LABELS[order.status as OrderStatus] ??
                    order.status,
                  PAYMENT_METHOD_LABELS[
                    order.paymentMethod as keyof typeof PAYMENT_METHOD_LABELS
                  ] ?? order.paymentMethod,
                ]
                  .filter(Boolean)
                  .join(' - ')}
              </p>
              {order.cancelledAt ? (
                <p className="text-sm text-ink-muted">
                  Cancelled {formatDateTime(order.cancelledAt)}
                  {order.cancellationReason
                    ? ` - ${order.cancellationReason}`
                    : ''}
                </p>
              ) : null}
            </section>
          ) : null}
        </div>
      </div>

      <section
        aria-labelledby="admin-refund-history-heading"
        className="flex flex-col gap-3 rounded-soft border border-line bg-white/85 p-5 shadow-sm"
      >
        <h2
          id="admin-refund-history-heading"
          className="font-display text-xl font-medium"
        >
          Confirmation history
        </h2>
        {data.history.length === 0 ? (
          <EmptyState title="No refund history recorded">
            Refund audit entries appear here as the refund progresses.
          </EmptyState>
        ) : (
          <ol className="flex flex-col gap-4 border-l border-line pl-4">
            {data.history.map((entry) => (
              <li key={entry.id} className="flex flex-col gap-0.5">
                <span className="text-sm font-medium text-ink">
                  {entry.action}
                </span>
                <span className="text-xs text-ink-muted">
                  {formatDateTime(entry.createdAt)} -{' '}
                  {entry.actorEmail ??
                    (entry.actorUserId !== null
                      ? `user #${entry.actorUserId}`
                      : 'system')}
                </span>
                {entry.detail ? (
                  <span className="text-sm break-words text-ink-muted">
                    {entry.detail}
                  </span>
                ) : null}
              </li>
            ))}
          </ol>
        )}
      </section>

      {dialog ? (
        <RefundDecisionDialog
          refund={refund}
          kind={dialog}
          onClose={() => setDialog(null)}
          onDone={(updated) => {
            setDialog(null);
            setNotice(
              dialog === 'confirm'
                ? `Refund #${updated.id} confirmed. Payment marked as refunded.`
                : `Refund #${updated.id} cancelled. The payment is PAID again.`,
            );
          }}
        />
      ) : null}
    </div>
  );
}

function RefundDecisionDialog({
  refund,
  kind,
  onClose,
  onDone,
}: {
  refund: RefundSummary;
  kind: 'confirm' | 'cancel';
  onClose: () => void;
  onDone: (refund: RefundSummary) => void;
}) {
  const confirm = useConfirmRefund(refund.id);
  const cancel = useCancelRefund(refund.id);
  const [note, setNote] = useState('');
  const [formError, setFormError] = useState<string | null>(null);
  const mutation = kind === 'confirm' ? confirm : cancel;
  const isConfirm = kind === 'confirm';

  const onSubmit = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    setFormError(null);
    const options = {
      onSuccess: (updated: RefundSummary) => onDone(updated),
      onError: (error: unknown) =>
        setFormError(messageForProblem(problemFromError(error))),
    };
    if (isConfirm) {
      confirm.mutate(note, options);
    } else {
      cancel.mutate(note, options);
    }
  };

  return (
    <AdminModal
      titleId="admin-refund-decision-title"
      title={isConfirm ? 'Confirm refund' : 'Cancel refund'}
      onClose={onClose}
      closeDisabled={mutation.isPending}
    >
      <p className="mb-4 text-sm text-ink-muted">
        {isConfirm
          ? 'Confirm that the money has gone back to the customer. The refund is marked completed and the payment refunded.'
          : 'Withdraw this refund before it executes. The payment returns to PAID and no money is returned.'}
      </p>
      <form onSubmit={onSubmit} noValidate className="flex flex-col gap-4">
        {formError ? <Alert tone="error">{formError}</Alert> : null}
        <AdminTextAreaField
          id="admin-refund-decision-note"
          label="Note (optional)"
          value={note}
          maxLength={500}
          rows={2}
          onChange={(event) => setNote(event.target.value)}
        />
        <div className="flex flex-wrap gap-2">
          <button
            type="submit"
            disabled={mutation.isPending}
            className={adminButtonPrimary}
          >
            {mutation.isPending
              ? isConfirm
                ? 'Confirming…'
                : 'Cancelling…'
              : isConfirm
                ? 'Confirm refund'
                : 'Confirm cancellation'}
          </button>
          <button
            type="button"
            onClick={onClose}
            disabled={mutation.isPending}
            className={adminButtonSecondary}
          >
            {isConfirm ? 'Back' : 'Keep refund'}
          </button>
        </div>
      </form>
    </AdminModal>
  );
}

export default AdminRefundDetailPage;

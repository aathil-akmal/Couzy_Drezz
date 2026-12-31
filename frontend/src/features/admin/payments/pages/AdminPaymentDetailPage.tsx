import { useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { Price } from '../../../../components/common/Price';
import { EmptyState, ErrorState } from '../../../../components/common/States';
import { Alert } from '../../../../components/ui/Alert';
import { formatDateTime } from '../../../../lib/formatters';
import { messageForProblem, problemFromError } from '../../../../lib/errors';
import { adminButtonDanger } from '../../components/AdminFields';
import {
  PAYMENT_METHOD_LABELS,
  PAYMENT_STATUS_LABELS,
  type OrderStatus,
} from '../../../orders/model/types';
import { OrderStatusBadge } from '../../../orders/components/OrderStatusBadge';
import { FakeGatewayControlsPanel } from '../components/FakeGatewayControlsPanel';
import { RefundDialog } from '../components/RefundDialog';
import { RefundFlags } from '../components/RefundFlags';
import { RefundStatusBadge } from '../components/RefundStatusBadge';
import { useAdminPayment } from '../hooks/useAdminPayments';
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

/** Admin payment detail with events, refunds and the refund action (Section 7.15). */
export function AdminPaymentDetailPage() {
  const { paymentId } = useParams<{ paymentId: string }>();
  const parsedId = Number(paymentId);
  const validId = Number.isInteger(parsedId) && parsedId > 0;
  const payment = useAdminPayment(validId ? parsedId : undefined);
  const [refundOpen, setRefundOpen] = useState(false);
  const [lastRefund, setLastRefund] = useState<RefundSummary | null>(null);

  if (!validId) {
    return (
      <div className="flex flex-col gap-4">
        <Link
          to="/admin/payments"
          className="inline-flex min-h-touch items-center self-start text-sm font-medium text-ink-muted underline decoration-line underline-offset-4 hover:text-ink"
        >
          Back to payments
        </Link>
        <ErrorState
          title="Payment not found."
          message="The payment id in the address is not valid."
        />
      </div>
    );
  }

  if (payment.isPending) {
    return (
      <div role="status" aria-live="polite" className="flex flex-col gap-3">
        <span className="sr-only">Loading payment...</span>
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

  if (payment.isError || !payment.data) {
    return (
      <div className="flex flex-col gap-4">
        <Link
          to="/admin/payments"
          className="inline-flex min-h-touch items-center self-start text-sm font-medium text-ink-muted underline decoration-line underline-offset-4 hover:text-ink"
        >
          Back to payments
        </Link>
        <ErrorState
          title="We couldn't load this payment."
          message={messageForProblem(
            problemFromError(payment.error),
            'The payment may not exist.',
          )}
          onRetry={() => void payment.refetch()}
          retrying={payment.isFetching}
        />
      </div>
    );
  }

  const data = payment.data;
  const canRefund = data.status === 'PAID';
  const order = data.order;

  return (
    <div className="flex flex-col gap-6">
      <div>
        <Link
          to="/admin/payments"
          className="inline-flex min-h-touch items-center text-sm font-medium text-ink-muted underline decoration-line underline-offset-4 hover:text-ink"
        >
          Back to payments
        </Link>
        <div className="mt-2 flex flex-wrap items-center gap-2">
          <h1 className="font-display text-3xl font-medium tracking-tight sm:text-4xl">
            Payment #{data.id}
          </h1>
          <span className="inline-flex rounded-pill bg-offwhite px-3 py-1 text-xs font-medium text-ink">
            {paymentStatusLabel(data.status)}
          </span>
          {data.stuck ? (
            <span className="inline-flex rounded-pill bg-blush/70 px-3 py-1 text-xs font-medium text-ink">
              Stuck
            </span>
          ) : null}
          {data.refundPending ? (
            <span className="inline-flex rounded-pill bg-butter/80 px-3 py-1 text-xs font-medium text-ink">
              Refund pending
            </span>
          ) : null}
          {data.chargeback ? (
            <span className="inline-flex rounded-pill bg-blush/70 px-3 py-1 text-xs font-medium text-ink">
              Chargeback
            </span>
          ) : null}
        </div>
        <p className="mt-2 text-sm text-ink-muted">
          {data.provider}
          {data.providerReference ? ` - ${data.providerReference}` : ''}
        </p>
      </div>

      {lastRefund ? (
        <Alert tone="success">
          Refund{' '}
          <Link
            to={`/admin/refunds/${lastRefund.id}`}
            className="font-medium underline underline-offset-4"
          >
            #{lastRefund.id}
          </Link>{' '}
          requested - current status: {refundStatusLabel(lastRefund.status)}.
        </Alert>
      ) : null}

      <section
        aria-labelledby="admin-payment-refund-heading"
        className="flex flex-col gap-3 rounded-soft border border-line bg-white/85 p-5 shadow-sm"
      >
        <h2
          id="admin-payment-refund-heading"
          className="font-display text-xl font-medium"
        >
          Refund action
        </h2>
        {canRefund ? (
          <>
            <p className="text-sm text-ink-muted">
              {data.provider === 'COD'
                ? 'Record an offline cash refund for this collected payment. A note is required.'
                : 'Start a full refund to the original payment method. Partial refunds are not supported.'}
            </p>
            <div>
              <button
                type="button"
                onClick={() => setRefundOpen(true)}
                className={adminButtonDanger}
              >
                Refund payment
              </button>
            </div>
          </>
        ) : data.status === 'REFUND_PENDING' ? (
          <p className="text-sm text-ink-muted">
            A refund is pending for this payment. Follow its progress on the
            linked refund record below.
          </p>
        ) : data.status === 'REFUNDED' ? (
          <p className="text-sm text-ink-muted">
            This payment has been refunded in full.
          </p>
        ) : data.status === 'CHARGEBACK' ? (
          <p className="text-sm text-ink-muted">
            A chargeback was recorded for this payment and flagged for admin
            follow-up. Chargebacks are never refunded automatically.
          </p>
        ) : (
          <p className="text-sm text-ink-muted">
            Only a PAID payment can be refunded.
          </p>
        )}
      </section>

      <FakeGatewayControlsPanel
        provider={data.provider}
        providerReference={data.providerReference}
      />

      <div className="grid gap-5 lg:grid-cols-2 lg:items-start">
        <section
          aria-labelledby="admin-payment-summary-heading"
          className="flex flex-col gap-3 rounded-soft border border-line bg-white/85 p-5 shadow-sm"
        >
          <h2
            id="admin-payment-summary-heading"
            className="font-display text-xl font-medium"
          >
            Payment details
          </h2>
          <dl className="grid gap-3 text-sm sm:grid-cols-2">
            <div>
              <dt className="text-ink-muted">Provider</dt>
              <dd className="font-medium text-ink">{data.provider}</dd>
            </div>
            <div>
              <dt className="text-ink-muted">Provider reference</dt>
              <dd className="font-medium break-all text-ink">
                {data.providerReference ?? '—'}
              </dd>
            </div>
            <div>
              <dt className="text-ink-muted">Amount</dt>
              <dd className="font-medium text-ink">
                <Price amount={data.amount} currency={data.currency} />
              </dd>
            </div>
            <div>
              <dt className="text-ink-muted">Method detail</dt>
              <dd className="font-medium text-ink">
                {data.methodDetail ?? '—'}
              </dd>
            </div>
            <div>
              <dt className="text-ink-muted">Paid</dt>
              <dd className="font-medium text-ink">
                {data.paidAt ? formatDateTime(data.paidAt) : 'Not paid'}
              </dd>
            </div>
            <div>
              <dt className="text-ink-muted">Refunded</dt>
              <dd className="font-medium text-ink">
                {data.refundedAt
                  ? formatDateTime(data.refundedAt)
                  : 'Not refunded'}
              </dd>
            </div>
            <div>
              <dt className="text-ink-muted">Created</dt>
              <dd className="font-medium text-ink">
                {formatDateTime(data.createdAt)}
              </dd>
            </div>
            <div>
              <dt className="text-ink-muted">Updated</dt>
              <dd className="font-medium text-ink">
                {formatDateTime(data.updatedAt)}
              </dd>
            </div>
            {data.providerRefundReference ? (
              <div className="sm:col-span-2">
                <dt className="text-ink-muted">Provider refund reference</dt>
                <dd className="font-medium break-all text-ink">
                  {data.providerRefundReference}
                </dd>
              </div>
            ) : null}
            {data.failureCode || data.failureMessage ? (
              <div className="sm:col-span-2">
                <dt className="text-ink-muted">Failure</dt>
                <dd className="font-medium text-ink">
                  {[data.failureCode, data.failureMessage]
                    .filter(Boolean)
                    .join(' - ')}
                </dd>
              </div>
            ) : null}
          </dl>
        </section>

        <section
          aria-labelledby="admin-payment-order-heading"
          className="flex flex-col gap-3 rounded-soft border border-line bg-white/85 p-5 shadow-sm"
        >
          <h2
            id="admin-payment-order-heading"
            className="font-display text-xl font-medium"
          >
            Linked order
          </h2>
          {order ? (
            <>
              <div className="flex flex-wrap items-center gap-2">
                <Link
                  to={`/admin/orders/${encodeURIComponent(order.orderNumber)}`}
                  className="inline-flex min-h-touch items-center font-medium text-ink underline decoration-line underline-offset-4 hover:decoration-ink"
                >
                  {order.orderNumber}
                </Link>
                <OrderStatusBadge status={order.status as OrderStatus} />
              </div>
              <dl className="grid gap-3 text-sm sm:grid-cols-2">
                <div>
                  <dt className="text-ink-muted">Customer</dt>
                  <dd className="font-medium text-ink">
                    {order.customerName || 'Customer'}
                  </dd>
                  <dd className="text-xs text-ink-muted">
                    {order.customerEmail ?? `User #${order.userId}`}
                  </dd>
                </div>
                <div>
                  <dt className="text-ink-muted">Payment method</dt>
                  <dd className="font-medium text-ink">
                    {PAYMENT_METHOD_LABELS[
                      order.paymentMethod as keyof typeof PAYMENT_METHOD_LABELS
                    ] ?? order.paymentMethod}
                  </dd>
                </div>
                <div>
                  <dt className="text-ink-muted">Order total</dt>
                  <dd className="font-medium text-ink">
                    <Price
                      amount={order.grandTotal}
                      currency={order.currency}
                    />
                  </dd>
                </div>
                <div>
                  <dt className="text-ink-muted">Placed</dt>
                  <dd className="font-medium text-ink">
                    {formatDateTime(order.placedAt)}
                  </dd>
                </div>
                {order.shippedAt ? (
                  <div>
                    <dt className="text-ink-muted">Shipped</dt>
                    <dd className="font-medium text-ink">
                      {formatDateTime(order.shippedAt)}
                    </dd>
                  </div>
                ) : null}
                {order.deliveredAt ? (
                  <div>
                    <dt className="text-ink-muted">Delivered</dt>
                    <dd className="font-medium text-ink">
                      {formatDateTime(order.deliveredAt)}
                    </dd>
                  </div>
                ) : null}
                {order.cancelledAt ? (
                  <div className="sm:col-span-2">
                    <dt className="text-ink-muted">Cancelled</dt>
                    <dd className="font-medium text-ink">
                      {formatDateTime(order.cancelledAt)}
                      {order.cancellationReason
                        ? ` - ${order.cancellationReason}`
                        : ''}
                    </dd>
                  </div>
                ) : null}
              </dl>
            </>
          ) : (
            <p className="text-sm text-ink-muted">
              Linked order details are unavailable.
            </p>
          )}
        </section>
      </div>

      <section
        aria-labelledby="admin-payment-refunds-heading"
        className="flex flex-col gap-3 rounded-soft border border-line bg-white/85 p-5 shadow-sm"
      >
        <h2
          id="admin-payment-refunds-heading"
          className="font-display text-xl font-medium"
        >
          Refunds
        </h2>
        {data.refunds.length === 0 ? (
          <p className="text-sm text-ink-muted">
            No refunds recorded for this payment.
          </p>
        ) : (
          <ul className="flex flex-col gap-3">
            {data.refunds.map((refund) => (
              <li
                key={refund.id}
                className="flex flex-col gap-2 rounded-soft border border-line bg-white/70 p-3 text-sm"
              >
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <Link
                    to={`/admin/refunds/${refund.id}`}
                    className="inline-flex min-h-touch items-center font-medium text-ink underline decoration-line underline-offset-4 hover:decoration-ink"
                  >
                    Refund #{refund.id}
                  </Link>
                  <span className="flex flex-wrap items-center gap-2">
                    <RefundStatusBadge status={refund.status} />
                    <RefundFlags refund={refund} />
                  </span>
                </div>
                <div className="flex flex-wrap gap-x-4 gap-y-1 text-ink-muted">
                  <span>
                    <Price amount={refund.amount} currency={refund.currency} />
                  </span>
                  <span>{refundModeLabel(refund.mode)}</span>
                  <span>{refundOriginLabel(refund.origin)}</span>
                  <span>{refundStatusLabel(refund.status)}</span>
                </div>
                <p className="text-ink-muted">
                  Reason: {refund.reason}
                  {refund.providerStatus
                    ? ` - Provider status: ${refund.providerStatus}`
                    : ''}
                </p>
                {refund.note ? (
                  <p className="text-ink-muted">Note: {refund.note}</p>
                ) : null}
              </li>
            ))}
          </ul>
        )}
      </section>

      <section
        aria-labelledby="admin-payment-attempts-heading"
        className="flex flex-col gap-3 rounded-soft border border-line bg-white/85 p-5 shadow-sm"
      >
        <h2
          id="admin-payment-attempts-heading"
          className="font-display text-xl font-medium"
        >
          Order payment attempts
        </h2>
        {data.attempts.length === 0 ? (
          <p className="text-sm text-ink-muted">
            No payment attempts recorded.
          </p>
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full min-w-[640px] text-left text-sm">
              <thead className="border-b border-line text-xs tracking-[0.12em] text-ink-muted uppercase">
                <tr>
                  <th scope="col" className="px-3 py-2">
                    Payment
                  </th>
                  <th scope="col" className="px-3 py-2">
                    Provider
                  </th>
                  <th scope="col" className="px-3 py-2">
                    Reference
                  </th>
                  <th scope="col" className="px-3 py-2">
                    Status
                  </th>
                  <th scope="col" className="px-3 py-2">
                    Amount
                  </th>
                  <th scope="col" className="px-3 py-2">
                    Created
                  </th>
                </tr>
              </thead>
              <tbody className="divide-y divide-line">
                {data.attempts.map((attempt) => (
                  <tr key={attempt.id}>
                    <td className="px-3 py-2">
                      {attempt.id === data.id ? (
                        <span className="font-medium">#{attempt.id}</span>
                      ) : (
                        <Link
                          to={`/admin/payments/${attempt.id}`}
                          className="inline-flex min-h-touch items-center font-medium text-ink underline decoration-line underline-offset-4 hover:decoration-ink"
                        >
                          #{attempt.id}
                        </Link>
                      )}
                    </td>
                    <td className="px-3 py-2">{attempt.provider}</td>
                    <td className="px-3 py-2 break-all">
                      {attempt.providerReference ?? '—'}
                    </td>
                    <td className="px-3 py-2">
                      {paymentStatusLabel(attempt.status)}
                    </td>
                    <td className="px-3 py-2">
                      <Price
                        amount={attempt.amount}
                        currency={attempt.currency}
                      />
                    </td>
                    <td className="px-3 py-2 text-ink-muted">
                      {formatDateTime(attempt.createdAt)}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </section>

      <section
        aria-labelledby="admin-payment-events-heading"
        className="flex flex-col gap-3 rounded-soft border border-line bg-white/85 p-5 shadow-sm"
      >
        <h2
          id="admin-payment-events-heading"
          className="font-display text-xl font-medium"
        >
          Webhook events
        </h2>
        {data.events.length === 0 ? (
          <EmptyState title="No processed webhook events recorded">
            Processed and sanitised webhook events for this payment appear here.
          </EmptyState>
        ) : (
          <ol className="flex flex-col gap-4 border-l border-line pl-4">
            {data.events.map((event) => (
              <li key={event.id} className="flex flex-col gap-1 text-sm">
                <div className="flex flex-wrap items-center gap-2">
                  <span className="font-medium text-ink">
                    {event.eventType}
                  </span>
                  <span className="inline-flex rounded-pill bg-offwhite px-2.5 py-1 text-xs font-medium text-ink">
                    {event.processingResult}
                  </span>
                  <span className="text-xs text-ink-muted">
                    {event.signatureVerified
                      ? 'Signature verified'
                      : 'Signature not verified'}
                  </span>
                </div>
                <span className="text-xs break-all text-ink-muted">
                  {event.provider}
                  {event.providerEventId ? ` - ${event.providerEventId}` : ''}
                </span>
                <span className="text-xs text-ink-muted">
                  Received {formatDateTime(event.receivedAt)}
                  {event.processedAt
                    ? ` - Processed ${formatDateTime(event.processedAt)}`
                    : ''}
                </span>
                {event.payload ? (
                  <details className="mt-1">
                    <summary className="inline-flex min-h-touch cursor-pointer items-center text-xs font-medium text-ink underline underline-offset-4">
                      Show sanitised payload
                    </summary>
                    <pre className="mt-1 overflow-x-auto rounded-soft border border-line bg-white p-2 text-xs">
                      {event.payload}
                    </pre>
                  </details>
                ) : null}
              </li>
            ))}
          </ol>
        )}
      </section>

      {refundOpen ? (
        <RefundDialog
          payment={data}
          onClose={() => setRefundOpen(false)}
          onDone={(refund) => {
            setRefundOpen(false);
            setLastRefund(refund);
          }}
        />
      ) : null}
    </div>
  );
}

export default AdminPaymentDetailPage;

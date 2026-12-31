import { useEffect, useRef, useState, type FormEvent } from 'react';
import {
  Link,
  useNavigate,
  useParams,
  useSearchParams,
} from 'react-router-dom';
import { Price } from '../../../components/common/Price';
import { ErrorState } from '../../../components/common/States';
import { Alert } from '../../../components/ui/Alert';
import { formatDateTime } from '../../../lib/formatters';
import { messageForProblem, problemFromError } from '../../../lib/errors';
import { newIdempotencyKey } from '../../checkout/model/types';
import { formatCountdown, useCountdown } from '../hooks/useCountdown';
import {
  useCancelOrder,
  useOrderQuery,
  useRetryPayment,
} from '../hooks/useOrders';
import {
  ORDER_STATUS_LABELS,
  PAYMENT_METHOD_LABELS,
  PAYMENT_STATUS_LABELS,
  type OrderAddress,
  type OrderStatus,
} from '../model/types';
import { OrderStatusBadge } from '../components/OrderStatusBadge';

function statusLabel(value: string | null): string {
  if (!value) {
    return 'Placed';
  }
  return ORDER_STATUS_LABELS[value as OrderStatus] ?? value;
}

function redirectPath(url: string): string {
  if (url.startsWith('http')) {
    try {
      const parsed = new URL(url);
      return `${parsed.pathname}${parsed.search}`;
    } catch {
      return '/account/orders';
    }
  }
  return url;
}

function AddressBlock({
  title,
  address,
}: {
  title: string;
  address: OrderAddress;
}) {
  return (
    <div>
      <h3 className="text-sm font-medium text-ink">{title}</h3>
      <address className="mt-1 text-sm leading-relaxed text-ink-muted not-italic">
        {address.recipientName} - {address.phone}
        <br />
        {address.line1}
        {address.line2 ? (
          <>
            <br />
            {address.line2}
          </>
        ) : null}
        <br />
        {address.city}, {address.district}, {address.province}{' '}
        {address.postalCode}
        <br />
        {address.countryCode}
      </address>
    </div>
  );
}

export function OrderDetailPage() {
  const { orderNumber } = useParams<{ orderNumber: string }>();
  const [searchParams, setSearchParams] = useSearchParams();
  const navigate = useNavigate();
  const order = useOrderQuery(orderNumber);

  const cancel = useCancelOrder();
  const retry = useRetryPayment();

  const [cancelOpen, setCancelOpen] = useState(false);
  const [reason, setReason] = useState('');
  const [actionError, setActionError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  const [retryKey, setRetryKey] = useState(() => newIdempotencyKey('RETRY'));
  const retryOrderRef = useRef(orderNumber);
  useEffect(() => {
    if (retryOrderRef.current !== orderNumber) {
      retryOrderRef.current = orderNumber;
      setRetryKey(newIdempotencyKey('RETRY'));
      setActionError(null);
      setNotice(null);
      setCancelOpen(false);
    }
  }, [orderNumber]);

  const placed = searchParams.get('placed') === '1';
  const dismissPlaced = () => {
    const next = new URLSearchParams(searchParams);
    next.delete('placed');
    setSearchParams(next, { replace: true });
  };

  const remainingSeconds = useCountdown(
    order.data?.status === 'AWAITING_PAYMENT'
      ? (order.data.stockReservedUntil ?? null)
      : null,
  );

  if (order.isPending) {
    return (
      <div role="status" aria-live="polite" className="flex flex-col gap-3">
        <span className="sr-only">Loading order...</span>
        <div
          aria-hidden="true"
          className="h-24 animate-pulse rounded-soft bg-white/70"
        />
        <div
          aria-hidden="true"
          className="h-40 animate-pulse rounded-soft bg-white/70"
        />
      </div>
    );
  }

  if (order.isError || !order.data) {
    return (
      <ErrorState
        title="We couldn't load this order."
        message={messageForProblem(
          problemFromError(order.error),
          'The order may not exist or belongs to another account.',
        )}
        onRetry={() => void order.refetch()}
        retrying={order.isFetching}
      />
    );
  }

  const data = order.data;
  const holdActive = remainingSeconds !== null && remainingSeconds > 0;
  const isOnlineAwaiting =
    data.status === 'AWAITING_PAYMENT' && data.paymentMethod === 'ONLINE';
  const canCancel =
    data.status === 'AWAITING_PAYMENT' || data.status === 'PROCESSING';
  const paidOnlineProcessing =
    data.status === 'PROCESSING' && data.paymentMethod === 'ONLINE';
  const cancellingPaidOnline =
    data.paymentMethod === 'ONLINE' && data.payment?.status === 'PAID';
  const refundPending = data.payment?.status === 'REFUND_PENDING';
  const refunded = data.payment?.status === 'REFUNDED';

  const onRetryPayment = () => {
    if (!orderNumber) {
      return;
    }
    setActionError(null);
    setNotice(null);
    retry.mutate(
      { orderNumber, idempotencyKey: retryKey },
      {
        onSuccess: (result) => {
          if (result.payment.redirectUrl) {
            navigate(redirectPath(result.payment.redirectUrl));
          } else {
            void order.refetch();
          }
        },
        onError: (error) =>
          setActionError(messageForProblem(problemFromError(error))),
      },
    );
  };

  const onCancel = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    if (!orderNumber) {
      return;
    }
    setActionError(null);
    setNotice(null);
    cancel.mutate(
      { orderNumber, reason },
      {
        onSuccess: () => {
          setCancelOpen(false);
          setReason('');
          setNotice(
            cancellingPaidOnline
              ? 'Your order has been cancelled, reserved stock released and a full refund is being processed.'
              : 'Your order has been cancelled and reserved stock released.',
          );
        },
        onError: (error) =>
          setActionError(messageForProblem(problemFromError(error))),
      },
    );
  };

  return (
    <section aria-labelledby="order-heading" className="flex flex-col gap-5">
      <div>
        <Link
          to="/account/orders"
          className="inline-flex min-h-touch items-center text-sm font-medium text-ink-muted underline decoration-line underline-offset-4 hover:text-ink"
        >
          Back to orders
        </Link>
        <div className="mt-2 flex flex-wrap items-center gap-3">
          <h1
            id="order-heading"
            className="font-display text-3xl font-medium tracking-tight sm:text-4xl"
          >
            {data.orderNumber}
          </h1>
          <OrderStatusBadge status={data.status} />
        </div>
        <p className="mt-2 text-sm text-ink-muted">
          Placed {formatDateTime(data.placedAt)} -{' '}
          {PAYMENT_METHOD_LABELS[data.paymentMethod]}
        </p>
      </div>

      {placed ? (
        <div className="flex flex-col gap-2">
          <Alert tone="success">
            Thank you! Your order is confirmed and being prepared.
          </Alert>
          <button
            type="button"
            onClick={dismissPlaced}
            className="self-start text-sm font-medium text-ink underline underline-offset-4"
          >
            Dismiss
          </button>
        </div>
      ) : null}
      {notice ? <Alert tone="success">{notice}</Alert> : null}
      {actionError ? <Alert tone="error">{actionError}</Alert> : null}

      {isOnlineAwaiting ? (
        <section
          aria-labelledby="payment-pending-heading"
          className="flex flex-col gap-3 rounded-soft border border-line bg-white/90 p-5 shadow-sm"
        >
          <h2
            id="payment-pending-heading"
            className="font-display text-xl font-medium"
          >
            Complete your payment
          </h2>
          {holdActive ? (
            <p className="text-sm text-ink">
              Stock is reserved for you for{' '}
              <strong>{formatCountdown(remainingSeconds ?? 0)}</strong>. Finish
              the online payment before the hold expires.
            </p>
          ) : (
            <Alert tone="error">
              The reservation hold has expired. This order will be cancelled
              automatically and the reserved stock released.
            </Alert>
          )}
          <div className="flex flex-wrap gap-2">
            {holdActive && data.payment?.redirectUrl ? (
              <Link
                to={redirectPath(data.payment.redirectUrl)}
                className="inline-flex min-h-touch items-center justify-center rounded-pill border border-ink bg-ink px-5 text-sm font-medium text-white"
              >
                Continue to payment
              </Link>
            ) : null}
            {holdActive ? (
              <button
                type="button"
                onClick={onRetryPayment}
                disabled={retry.isPending}
                className="inline-flex min-h-touch items-center justify-center rounded-pill border border-line bg-white px-5 text-sm font-medium text-ink hover:bg-offwhite disabled:opacity-60"
              >
                {retry.isPending ? 'Starting payment...' : 'Retry payment'}
              </button>
            ) : (
              <button
                type="button"
                onClick={() => void order.refetch()}
                disabled={order.isFetching}
                className="inline-flex min-h-touch items-center justify-center rounded-pill border border-line bg-white px-5 text-sm font-medium text-ink hover:bg-offwhite disabled:opacity-60"
              >
                {order.isFetching ? 'Refreshing...' : 'Refresh status'}
              </button>
            )}
          </div>
          <p className="text-xs text-ink-muted">
            Retrying while the hold is active reuses the same retry attempt if
            the request fails.
          </p>
        </section>
      ) : null}

      {data.status === 'SHIPPED' ? (
        <Alert tone="info">
          Your order has shipped
          {data.carrier ? ` with ${data.carrier}` : ''}
          {data.trackingNumber ? ` (tracking ${data.trackingNumber})` : ''}.
          Tracking details are below.
        </Alert>
      ) : null}
      {data.status === 'DELIVERED' ? (
        <Alert tone="success">
          Delivered
          {data.deliveredAt ? ` on ${formatDateTime(data.deliveredAt)}` : ''}.
          Thank you for shopping with Couzy Drezz.
        </Alert>
      ) : null}

      {data.cancelledAt ? (
        <Alert tone="info">
          Cancelled {formatDateTime(data.cancelledAt)}
          {data.cancellationReason ? ` - ${data.cancellationReason}` : ''}. Any
          reserved stock has been released.
          {refundPending
            ? ' A full refund is being processed to your original payment method.'
            : null}
          {refunded
            ? ` Your payment has been refunded in full${data.payment?.refundedAt ? ` on ${formatDateTime(data.payment.refundedAt)}` : ''}.`
            : null}
        </Alert>
      ) : null}

      <section
        aria-labelledby="items-heading"
        className="flex flex-col gap-3 rounded-soft border border-line bg-white/90 p-5 shadow-sm"
      >
        <h2 id="items-heading" className="font-display text-xl font-medium">
          Items
        </h2>
        <ul className="flex flex-col gap-4">
          {data.items.map((item) => (
            <li key={item.id} className="flex items-start gap-3">
              {item.imageUrl ? (
                <img
                  src={item.imageUrl}
                  alt=""
                  className="size-16 shrink-0 rounded-soft object-cover"
                />
              ) : (
                <div
                  aria-hidden="true"
                  className="size-16 shrink-0 rounded-soft bg-lilac/40"
                />
              )}
              <div className="flex min-w-0 flex-1 flex-col">
                <Link
                  to={`/product/${item.productSlug}`}
                  className="font-medium text-ink underline decoration-line underline-offset-4 hover:decoration-ink"
                >
                  {item.productName}
                </Link>
                <span className="text-sm text-ink-muted">
                  {item.colorName} / {item.sizeLabel} - {item.variantSku}
                </span>
                <span className="text-sm text-ink-muted">
                  Qty {item.quantity} x{' '}
                  <Price amount={item.unitPrice} currency={data.currency} />
                </span>
              </div>
              <Price
                amount={item.lineTotal}
                currency={data.currency}
                className="shrink-0 text-sm font-medium"
              />
            </li>
          ))}
        </ul>

        <dl className="flex flex-col gap-2 border-t border-line pt-3 text-sm">
          <div className="flex justify-between gap-3">
            <dt className="text-ink-muted">Subtotal</dt>
            <dd>
              <Price amount={data.subtotal} currency={data.currency} />
            </dd>
          </div>
          <div className="flex justify-between gap-3">
            <dt className="text-ink-muted">Flat shipping</dt>
            <dd>
              <Price amount={data.shippingFee} currency={data.currency} />
            </dd>
          </div>
          <div className="flex justify-between gap-3">
            <dt className="text-ink-muted">Tax</dt>
            <dd>
              <Price amount={data.taxTotal} currency={data.currency} />
            </dd>
          </div>
          {Number(data.discountTotal) > 0 ? (
            <div className="flex justify-between gap-3">
              <dt className="text-ink-muted">Discount</dt>
              <dd>
                -<Price amount={data.discountTotal} currency={data.currency} />
              </dd>
            </div>
          ) : null}
          <div className="flex justify-between gap-3 border-t border-line pt-2 text-base font-medium">
            <dt>Total</dt>
            <dd>
              <Price amount={data.grandTotal} currency={data.currency} />
            </dd>
          </div>
        </dl>
      </section>

      <div className="grid gap-5 sm:grid-cols-2">
        <section
          aria-labelledby="addresses-heading"
          className="flex flex-col gap-4 rounded-soft border border-line bg-white/90 p-5 shadow-sm"
        >
          <h2
            id="addresses-heading"
            className="font-display text-xl font-medium"
          >
            Delivery details
          </h2>
          {data.shippingAddress ? (
            <AddressBlock
              title="Shipping address"
              address={data.shippingAddress}
            />
          ) : null}
          {data.billingAddress ? (
            <AddressBlock
              title="Billing address"
              address={data.billingAddress}
            />
          ) : (
            <p className="text-sm text-ink-muted">
              Billing address is the same as shipping.
            </p>
          )}
        </section>

        <section
          aria-labelledby="payment-heading"
          className="flex flex-col gap-3 rounded-soft border border-line bg-white/90 p-5 shadow-sm"
        >
          <h2 id="payment-heading" className="font-display text-xl font-medium">
            Payment
          </h2>
          <p className="text-sm text-ink-muted">
            Method: {PAYMENT_METHOD_LABELS[data.paymentMethod]}
          </p>
          {data.payment ? (
            <dl className="flex flex-col gap-1 text-sm">
              <div className="flex justify-between gap-3">
                <dt className="text-ink-muted">Status</dt>
                <dd className="font-medium text-ink">
                  {PAYMENT_STATUS_LABELS[data.payment.status] ??
                    data.payment.status}
                </dd>
              </div>
              <div className="flex justify-between gap-3">
                <dt className="text-ink-muted">Amount</dt>
                <dd>
                  <Price
                    amount={data.payment.amount}
                    currency={data.payment.currency}
                  />
                </dd>
              </div>
              {data.payment.paidAt ? (
                <div className="flex justify-between gap-3">
                  <dt className="text-ink-muted">Paid</dt>
                  <dd>{formatDateTime(data.payment.paidAt)}</dd>
                </div>
              ) : null}
              {data.payment.refundedAt ? (
                <div className="flex justify-between gap-3">
                  <dt className="text-ink-muted">Refunded</dt>
                  <dd>{formatDateTime(data.payment.refundedAt)}</dd>
                </div>
              ) : null}
            </dl>
          ) : (
            <p className="text-sm text-ink-muted">No payment recorded yet.</p>
          )}
          {data.paymentMethod === 'COD' && data.status !== 'CANCELLED' ? (
            <p className="text-sm text-ink-muted">
              Pay <Price amount={data.grandTotal} currency={data.currency} /> in
              cash when your order is delivered.
            </p>
          ) : null}
          {refundPending ? (
            <p className="text-sm text-ink-muted">
              Refund pending: a full refund of{' '}
              <Price
                amount={data.payment?.amount ?? data.grandTotal}
                currency={data.currency}
              />{' '}
              is being processed to your original payment method. You will see
              the refunded status here once it completes.
            </p>
          ) : null}
          {refunded ? (
            <p className="text-sm text-ink-muted">
              This payment has been refunded in full
              {data.payment?.refundedAt
                ? ` on ${formatDateTime(data.payment.refundedAt)}`
                : ''}
              .
            </p>
          ) : null}
          {paidOnlineProcessing ? (
            <p className="text-sm text-ink-muted">
              This order is paid and being prepared. You can cancel it before it
              ships and a full refund will be started automatically to your
              original payment method.
            </p>
          ) : null}
        </section>
      </div>

      <section
        aria-labelledby="tracking-heading"
        className="flex flex-col gap-3 rounded-soft border border-line bg-white/90 p-5 shadow-sm"
      >
        <h2 id="tracking-heading" className="font-display text-xl font-medium">
          Tracking
        </h2>
        {data.carrier ||
        data.trackingNumber ||
        data.trackingUrl ||
        data.shippedAt ||
        data.deliveredAt ? (
          <dl className="grid gap-3 text-sm sm:grid-cols-2">
            {data.carrier ? (
              <div>
                <dt className="text-ink-muted">Carrier</dt>
                <dd className="font-medium text-ink">{data.carrier}</dd>
              </div>
            ) : null}
            {data.trackingNumber ? (
              <div>
                <dt className="text-ink-muted">Tracking number</dt>
                <dd className="font-medium text-ink">{data.trackingNumber}</dd>
              </div>
            ) : null}
            {data.shippedAt ? (
              <div>
                <dt className="text-ink-muted">Shipped</dt>
                <dd className="font-medium text-ink">
                  {formatDateTime(data.shippedAt)}
                </dd>
              </div>
            ) : null}
            {data.deliveredAt ? (
              <div>
                <dt className="text-ink-muted">Delivered</dt>
                <dd className="font-medium text-ink">
                  {formatDateTime(data.deliveredAt)}
                </dd>
              </div>
            ) : null}
            {data.trackingUrl ? (
              <div className="sm:col-span-2">
                <dt className="text-ink-muted">Tracking link</dt>
                <dd>
                  <a
                    href={data.trackingUrl}
                    target="_blank"
                    rel="noreferrer"
                    className="inline-flex min-h-touch items-center font-medium text-ink underline underline-offset-4"
                  >
                    Open carrier tracking
                  </a>
                </dd>
              </div>
            ) : null}
          </dl>
        ) : (
          <p className="text-sm text-ink-muted">
            {data.status === 'CANCELLED'
              ? 'This order was cancelled before dispatch.'
              : 'Tracking details appear here once your order ships.'}
          </p>
        )}
      </section>

      <section
        aria-labelledby="history-heading"
        className="flex flex-col gap-3 rounded-soft border border-line bg-white/90 p-5 shadow-sm"
      >
        <h2 id="history-heading" className="font-display text-xl font-medium">
          Order timeline
        </h2>
        <ol className="flex flex-col gap-4 border-l border-line pl-4">
          {data.statusHistory.map((entry, index) => (
            <li
              key={`${entry.toStatus}-${entry.createdAt}-${index}`}
              className="flex flex-col"
            >
              <span className="text-sm font-medium text-ink">
                {entry.fromStatus
                  ? `${statusLabel(entry.fromStatus)} -> ${statusLabel(entry.toStatus)}`
                  : statusLabel(entry.toStatus)}
              </span>
              <span className="text-xs text-ink-muted">
                {formatDateTime(entry.createdAt)}
              </span>
              {entry.note ? (
                <span className="text-sm text-ink-muted">{entry.note}</span>
              ) : null}
            </li>
          ))}
        </ol>
      </section>

      {canCancel ? (
        <section
          aria-labelledby="cancel-heading"
          className="flex flex-col gap-3 rounded-soft border border-line bg-white/90 p-5 shadow-sm"
        >
          <h2 id="cancel-heading" className="font-display text-xl font-medium">
            Cancel this order
          </h2>
          {!cancelOpen ? (
            <>
              <p className="text-sm text-ink-muted">
                {data.status === 'AWAITING_PAYMENT'
                  ? 'You can cancel before paying. Reserved stock will be released.'
                  : cancellingPaidOnline
                    ? 'You can cancel before the order ships. Reserved stock will be released and a full refund will be started to your original payment method.'
                    : 'You can cancel before the order ships. Reserved stock will be released.'}
              </p>
              <button
                type="button"
                onClick={() => setCancelOpen(true)}
                className="inline-flex min-h-touch items-center justify-center self-start rounded-pill border border-ink/30 bg-white px-5 text-sm font-medium text-ink hover:bg-blush/40"
              >
                Cancel order
              </button>
            </>
          ) : (
            <form onSubmit={onCancel} className="flex flex-col gap-3">
              <label
                htmlFor="cancel-reason"
                className="text-sm font-medium text-ink"
              >
                Reason (optional)
              </label>
              <textarea
                id="cancel-reason"
                value={reason}
                onChange={(event) => setReason(event.target.value)}
                maxLength={500}
                rows={3}
                className="min-h-24 w-full rounded-soft border border-line bg-white px-3.5 py-2 text-base text-ink focus-visible:border-ink"
              />
              <div className="flex flex-wrap gap-2">
                <button
                  type="submit"
                  disabled={cancel.isPending}
                  className="inline-flex min-h-touch items-center justify-center rounded-pill border border-ink bg-ink px-5 text-sm font-medium text-white hover:bg-ink/90 disabled:opacity-60"
                >
                  {cancel.isPending ? 'Cancelling...' : 'Confirm cancellation'}
                </button>
                <button
                  type="button"
                  onClick={() => setCancelOpen(false)}
                  disabled={cancel.isPending}
                  className="inline-flex min-h-touch items-center justify-center rounded-pill border border-line bg-white px-5 text-sm font-medium text-ink hover:bg-offwhite"
                >
                  Keep order
                </button>
              </div>
            </form>
          )}
        </section>
      ) : null}
    </section>
  );
}

export default OrderDetailPage;

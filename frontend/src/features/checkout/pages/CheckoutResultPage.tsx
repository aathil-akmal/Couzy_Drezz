import { Link, useSearchParams } from 'react-router-dom';
import { Price } from '../../../components/common/Price';
import { EmptyState, ErrorState } from '../../../components/common/States';
import { StoreFooter } from '../../../components/layout/StoreFooter';
import { StoreHeader } from '../../../components/layout/StoreHeader';
import { Alert } from '../../../components/ui/Alert';
import { messageForProblem, problemFromError } from '../../../lib/errors';
import { useOrderQuery } from '../../orders/hooks/useOrders';
import { formatCountdown, useCountdown } from '../../orders/hooks/useCountdown';
import { OrderStatusBadge } from '../../orders/components/OrderStatusBadge';
import type { OrderResponse } from '../../orders/model/types';

/**
 * Post-gateway landing page. Polls the server-owned order state until the
 * payment is confirmed (PROCESSING), declined (payment FAILED, still awaiting
 * retry) or the order is CANCELLED.
 */
export function CheckoutResultPage() {
  const [searchParams] = useSearchParams();
  const orderNumber = searchParams.get('order') ?? '';
  const order = useOrderQuery(orderNumber || undefined, {
    refetchInterval: (query) => {
      const data = query.state.data;
      if (!data) {
        return 2000;
      }
      const awaitingPayment =
        data.status === 'AWAITING_PAYMENT' &&
        (data.payment === null || data.payment.status === 'PENDING');
      return awaitingPayment ? 2000 : false;
    },
  });

  const remainingSeconds = useCountdown(
    order.data?.status === 'AWAITING_PAYMENT'
      ? (order.data.stockReservedUntil ?? null)
      : null,
  );

  return (
    <div className="flex min-h-dvh flex-col bg-offwhite text-ink">
      <StoreHeader />
      <main
        id="store-main"
        className="mx-auto flex w-full max-w-3xl flex-1 flex-col gap-5 px-5 py-8 sm:px-8 sm:py-10"
      >
        {!orderNumber ? (
          <EmptyState
            title="No order selected"
            action={
              <Link
                to="/account/orders"
                className="inline-flex min-h-touch items-center rounded-pill border border-ink bg-ink px-5 text-sm font-medium text-white"
              >
                View your orders
              </Link>
            }
          >
            Open this page from an online order's payment flow.
          </EmptyState>
        ) : order.isPending ? (
          <div role="status" aria-live="polite" className="flex flex-col gap-3">
            <span className="sr-only">Confirming payment...</span>
            <div
              aria-hidden="true"
              className="h-40 animate-pulse rounded-soft border border-line bg-white/70"
            />
          </div>
        ) : order.isError || !order.data ? (
          <ErrorState
            title="We couldn't load this order."
            message={messageForProblem(
              problemFromError(order.error),
              'The order may not exist or belongs to another account.',
            )}
            onRetry={() => void order.refetch()}
            retrying={order.isFetching}
          />
        ) : (
          <OrderResult order={order.data} remainingSeconds={remainingSeconds} />
        )}
      </main>
      <StoreFooter />
    </div>
  );
}

function OrderResult({
  order,
  remainingSeconds,
}: {
  order: OrderResponse;
  remainingSeconds: number | null;
}) {
  const paymentStatus = order.payment?.status ?? null;
  const awaiting =
    order.status === 'AWAITING_PAYMENT' &&
    (paymentStatus === null || paymentStatus === 'PENDING');
  const paymentFailed =
    order.status === 'AWAITING_PAYMENT' &&
    (paymentStatus === 'FAILED' ||
      paymentStatus === 'CANCELLED' ||
      paymentStatus === 'REFUND_PENDING');
  const holdActive = remainingSeconds !== null && remainingSeconds > 0;
  const confirmed =
    order.status === 'PROCESSING' ||
    order.status === 'SHIPPED' ||
    order.status === 'DELIVERED';
  const cancelled = order.status === 'CANCELLED';

  return (
    <section
      aria-labelledby="checkout-result-heading"
      className="flex flex-col gap-4 rounded-soft border border-line bg-white/90 p-5 shadow-sm sm:p-6"
    >
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div>
          <p className="text-xs font-medium tracking-[0.16em] text-ink-muted uppercase">
            Order {order.orderNumber}
          </p>
          <h1
            id="checkout-result-heading"
            className="mt-2 font-display text-3xl font-medium tracking-tight"
          >
            {awaiting
              ? 'Confirming payment'
              : confirmed
                ? 'Payment confirmed'
                : cancelled
                  ? 'Order cancelled'
                  : paymentFailed
                    ? 'Payment not completed'
                    : 'Order update'}
          </h1>
        </div>
        <OrderStatusBadge status={order.status} />
      </div>

      {awaiting ? (
        <>
          <div
            role="status"
            aria-live="polite"
            className="flex items-center gap-3 text-sm text-ink-muted"
          >
            <span
              aria-hidden="true"
              className="size-2.5 animate-pulse rounded-full bg-butter"
            />
            We're waiting for the payment gateway to confirm your payment. This
            page updates automatically.
          </div>
          {order.stockReservedUntil ? (
            <p className="text-sm text-ink">
              {holdActive ? (
                <>
                  Stock is reserved for you for{' '}
                  <strong>{formatCountdown(remainingSeconds ?? 0)}</strong>.
                </>
              ) : (
                'The reservation hold has expired. The order will be cancelled and stock released shortly.'
              )}
            </p>
          ) : null}
        </>
      ) : null}

      {confirmed ? (
        <Alert tone="success">
          Your payment was received and your order is being prepared. You can
          follow progress in your order timeline.
        </Alert>
      ) : null}

      {cancelled ? (
        <Alert tone="error">
          This order was cancelled
          {order.cancellationReason ? `: ${order.cancellationReason}` : '.'} Any
          reserved stock has been released. You can place a new order from your
          bag or the shop.
        </Alert>
      ) : null}

      {paymentFailed ? (
        <Alert tone="error">
          The payment attempt was not completed
          {order.payment?.failureMessage
            ? `: ${order.payment.failureMessage}`
            : '.'}{' '}
          {holdActive
            ? 'Your stock is still held. Open the order to retry payment before the hold expires.'
            : 'The reservation hold has expired, so the order cannot be paid online anymore.'}
        </Alert>
      ) : null}

      <dl className="flex flex-wrap items-center justify-between gap-3 border-t border-line pt-4 text-sm">
        <dt className="text-ink-muted">Order total</dt>
        <dd>
          <Price
            amount={order.grandTotal}
            currency={order.currency}
            className="text-lg font-medium"
          />
        </dd>
      </dl>

      <div className="flex flex-wrap gap-2">
        <Link
          to={`/account/orders/${encodeURIComponent(order.orderNumber)}`}
          className="inline-flex min-h-touch items-center justify-center rounded-pill border border-ink bg-ink px-5 text-sm font-medium text-white"
        >
          {paymentFailed && holdActive ? 'Retry payment' : 'View order details'}
        </Link>
        <Link
          to="/shop"
          className="inline-flex min-h-touch items-center justify-center rounded-pill border border-line bg-white px-5 text-sm font-medium text-ink hover:bg-offwhite"
        >
          Continue shopping
        </Link>
      </div>
    </section>
  );
}

export default CheckoutResultPage;

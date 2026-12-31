import { Link, useParams } from 'react-router-dom';
import { Price } from '../../../../components/common/Price';
import { ErrorState } from '../../../../components/common/States';
import { formatDateTime } from '../../../../lib/formatters';
import { messageForProblem, problemFromError } from '../../../../lib/errors';
import {
  ORDER_STATUS_LABELS,
  PAYMENT_METHOD_LABELS,
  PAYMENT_STATUS_LABELS,
  type OrderAddress,
  type OrderStatus,
} from '../../../orders/model/types';
import { OrderStatusBadge } from '../../../orders/components/OrderStatusBadge';
import { RefundStatusBadge } from '../../payments/components/RefundStatusBadge';
import { RefundFlags } from '../../payments/components/RefundFlags';
import { refundModeLabel, refundOriginLabel } from '../../payments/model/types';
import { AdminOrderActions } from '../components/AdminOrderActions';
import { useAdminOrder } from '../hooks/useAdminOrders';

function statusLabel(value: string | null): string {
  if (!value) {
    return 'Placed';
  }
  return ORDER_STATUS_LABELS[value as OrderStatus] ?? value;
}

function AddressBlock({
  title,
  address,
}: {
  title: string;
  address: OrderAddress | null;
}) {
  if (!address) {
    return null;
  }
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

/** Admin order detail with fulfilment, cancel and refund actions (Section 7.14). */
export function AdminOrderDetailPage() {
  const { orderNumber } = useParams<{ orderNumber: string }>();
  const order = useAdminOrder(orderNumber);

  if (order.isPending) {
    return (
      <div role="status" aria-live="polite" className="flex flex-col gap-3">
        <span className="sr-only">Loading order...</span>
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

  if (order.isError || !order.data) {
    return (
      <div className="flex flex-col gap-4">
        <Link
          to="/admin/orders"
          className="inline-flex min-h-touch items-center self-start text-sm font-medium text-ink-muted underline decoration-line underline-offset-4 hover:text-ink"
        >
          Back to order queue
        </Link>
        <ErrorState
          title="We couldn't load this order."
          message={messageForProblem(
            problemFromError(order.error),
            'The order may not exist.',
          )}
          onRetry={() => void order.refetch()}
          retrying={order.isFetching}
        />
      </div>
    );
  }

  const data = order.data;
  const customerName =
    [data.customer.firstName, data.customer.lastName]
      .filter(Boolean)
      .join(' ') || 'Customer';

  return (
    <div className="flex flex-col gap-6">
      <div>
        <Link
          to="/admin/orders"
          className="inline-flex min-h-touch items-center text-sm font-medium text-ink-muted underline decoration-line underline-offset-4 hover:text-ink"
        >
          Back to order queue
        </Link>
        <div className="mt-2 flex flex-wrap items-center gap-3">
          <h1 className="font-display text-3xl font-medium tracking-tight sm:text-4xl">
            {data.orderNumber}
          </h1>
          <OrderStatusBadge status={data.status} />
        </div>
        <p className="mt-2 text-sm text-ink-muted">
          Placed {formatDateTime(data.placedAt)} -{' '}
          {PAYMENT_METHOD_LABELS[data.paymentMethod]}
        </p>
      </div>

      <AdminOrderActions detail={data} />

      <div className="grid gap-5 lg:grid-cols-[1.5fr_1fr] lg:items-start">
        <section
          aria-labelledby="admin-order-items-heading"
          className="flex flex-col gap-3 rounded-soft border border-line bg-white/85 p-5 shadow-sm"
        >
          <h2
            id="admin-order-items-heading"
            className="font-display text-xl font-medium"
          >
            Items
          </h2>
          <ul className="flex flex-col gap-4">
            {data.items.map((item) => (
              <li
                key={item.id}
                className="flex items-start justify-between gap-3 text-sm"
              >
                <div className="min-w-0">
                  <p className="font-medium text-ink">{item.productName}</p>
                  <p className="text-ink-muted">
                    {item.colorName} / {item.sizeLabel} - {item.variantSku} -
                    variant #{item.variantId}
                  </p>
                  <p className="text-ink-muted">
                    Qty {item.quantity} x{' '}
                    <Price amount={item.unitPrice} currency={data.currency} />
                  </p>
                </div>
                <Price
                  amount={item.lineTotal}
                  currency={data.currency}
                  className="shrink-0 font-medium"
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
              <dt className="text-ink-muted">Shipping</dt>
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
            <div className="flex justify-between gap-3">
              <dt className="text-ink-muted">Discount</dt>
              <dd>
                -<Price amount={data.discountTotal} currency={data.currency} />
              </dd>
            </div>
            <div className="flex justify-between gap-3 border-t border-line pt-2 text-base font-medium">
              <dt>Total</dt>
              <dd>
                <Price amount={data.grandTotal} currency={data.currency} />
              </dd>
            </div>
          </dl>
        </section>

        <div className="flex flex-col gap-5">
          <section
            aria-labelledby="admin-order-customer-heading"
            className="flex flex-col gap-2 rounded-soft border border-line bg-white/85 p-5 shadow-sm"
          >
            <h2
              id="admin-order-customer-heading"
              className="font-display text-xl font-medium"
            >
              Customer
            </h2>
            <p className="text-sm font-medium text-ink">{customerName}</p>
            <p className="text-sm text-ink-muted">
              {data.customer.email ?? 'No email on file'}
            </p>
            <p className="text-sm text-ink-muted">
              {data.customer.phone ?? 'No phone on file'} - User #
              {data.customer.userId}
            </p>
          </section>

          <section
            aria-labelledby="admin-order-addresses-heading"
            className="flex flex-col gap-4 rounded-soft border border-line bg-white/85 p-5 shadow-sm"
          >
            <h2
              id="admin-order-addresses-heading"
              className="font-display text-xl font-medium"
            >
              Addresses
            </h2>
            <AddressBlock
              title="Shipping address"
              address={data.shippingAddress}
            />
            <AddressBlock
              title="Billing address"
              address={data.billingAddress}
            />
            {!data.billingAddress ? (
              <p className="text-sm text-ink-muted">
                Billing address is the same as shipping.
              </p>
            ) : null}
          </section>

          <section
            aria-labelledby="admin-order-hold-heading"
            className="flex flex-col gap-2 rounded-soft border border-line bg-white/85 p-5 shadow-sm"
          >
            <h2
              id="admin-order-hold-heading"
              className="font-display text-xl font-medium"
            >
              Fulfilment
            </h2>
            <dl className="flex flex-col gap-1 text-sm">
              <div className="flex justify-between gap-3">
                <dt className="text-ink-muted">Stock hold until</dt>
                <dd>
                  {data.stockReservedUntil
                    ? formatDateTime(data.stockReservedUntil)
                    : 'Not applicable'}
                </dd>
              </div>
              <div className="flex justify-between gap-3">
                <dt className="text-ink-muted">Shipped</dt>
                <dd>
                  {data.shippedAt ? formatDateTime(data.shippedAt) : 'Not yet'}
                </dd>
              </div>
              <div className="flex justify-between gap-3">
                <dt className="text-ink-muted">Delivered</dt>
                <dd>
                  {data.deliveredAt
                    ? formatDateTime(data.deliveredAt)
                    : 'Not yet'}
                </dd>
              </div>
              {data.carrier ? (
                <div className="flex justify-between gap-3">
                  <dt className="text-ink-muted">Carrier</dt>
                  <dd>{data.carrier}</dd>
                </div>
              ) : null}
              {data.trackingNumber ? (
                <div className="flex justify-between gap-3">
                  <dt className="text-ink-muted">Tracking</dt>
                  <dd>{data.trackingNumber}</dd>
                </div>
              ) : null}
              {data.trackingUrl ? (
                <div className="flex justify-between gap-3">
                  <dt className="text-ink-muted">Tracking link</dt>
                  <dd className="break-all">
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
          </section>
        </div>
      </div>

      <section
        aria-labelledby="admin-order-payments-heading"
        className="flex flex-col gap-3 rounded-soft border border-line bg-white/85 p-5 shadow-sm"
      >
        <h2
          id="admin-order-payments-heading"
          className="font-display text-xl font-medium"
        >
          Payment attempts
        </h2>
        {data.payments.length === 0 ? (
          <p className="text-sm text-ink-muted">
            No payment attempts recorded.
          </p>
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full min-w-[620px] text-left text-sm">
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
                {data.payments.map((payment) => (
                  <tr key={payment.id}>
                    <td className="px-3 py-2">
                      <Link
                        to={`/admin/payments/${payment.id}`}
                        className="inline-flex min-h-touch items-center font-medium text-ink underline decoration-line underline-offset-4 hover:decoration-ink"
                      >
                        #{payment.id}
                      </Link>
                    </td>
                    <td className="px-3 py-2">{payment.provider}</td>
                    <td className="px-3 py-2 break-all">
                      {payment.providerReference ?? '—'}
                    </td>
                    <td className="px-3 py-2">
                      {PAYMENT_STATUS_LABELS[payment.status] ?? payment.status}
                      {payment.failureMessage ? (
                        <span className="block text-xs text-ink-muted">
                          {payment.failureMessage}
                        </span>
                      ) : null}
                    </td>
                    <td className="px-3 py-2">
                      <Price
                        amount={payment.amount}
                        currency={payment.currency}
                      />
                    </td>
                    <td className="px-3 py-2 text-ink-muted">
                      {formatDateTime(payment.createdAt)}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </section>

      {data.refunds.length > 0 ? (
        <section
          aria-labelledby="admin-order-refunds-heading"
          className="flex flex-col gap-3 rounded-soft border border-line bg-white/85 p-5 shadow-sm"
        >
          <h2
            id="admin-order-refunds-heading"
            className="font-display text-xl font-medium"
          >
            Refunds
          </h2>
          <ul className="flex flex-col gap-3">
            {data.refunds.map((refund) => (
              <li
                key={refund.id}
                className="flex flex-col gap-1 rounded-soft border border-line bg-white/70 p-3 text-sm"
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
                <span className="text-ink-muted">
                  <Price amount={refund.amount} currency={refund.currency} /> -{' '}
                  {refundModeLabel(refund.mode)} -{' '}
                  {refundOriginLabel(refund.origin)}
                </span>
                <span className="text-ink-muted">{refund.reason}</span>
              </li>
            ))}
          </ul>
        </section>
      ) : null}

      <div className="grid gap-5 lg:grid-cols-2">
        <section
          aria-labelledby="admin-order-history-heading"
          className="flex flex-col gap-3 rounded-soft border border-line bg-white/85 p-5 shadow-sm"
        >
          <h2
            id="admin-order-history-heading"
            className="font-display text-xl font-medium"
          >
            Status history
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
                  {entry.changedByUserId
                    ? ` - user #${entry.changedByUserId}`
                    : ' - system'}
                </span>
                {entry.note ? (
                  <span className="text-sm text-ink-muted">{entry.note}</span>
                ) : null}
              </li>
            ))}
          </ol>
        </section>

        <section
          aria-labelledby="admin-order-movements-heading"
          className="flex flex-col gap-3 rounded-soft border border-line bg-white/85 p-5 shadow-sm"
        >
          <h2
            id="admin-order-movements-heading"
            className="font-display text-xl font-medium"
          >
            Stock movements
          </h2>
          {data.stockMovements.length === 0 ? (
            <p className="text-sm text-ink-muted">
              No stock movements recorded for this order.
            </p>
          ) : (
            <ul className="flex flex-col gap-3 text-sm">
              {data.stockMovements.map((movement) => (
                <li
                  key={movement.id}
                  className="flex flex-col gap-0.5 rounded-soft border border-line bg-white/70 p-3"
                >
                  <span className="font-medium text-ink">
                    {movement.type} - variant #{movement.variantId}
                  </span>
                  <span className="text-xs text-ink-muted">
                    On hand {movement.onHandDelta >= 0 ? '+' : ''}
                    {movement.onHandDelta} - Reserved{' '}
                    {movement.reservedDelta >= 0 ? '+' : ''}
                    {movement.reservedDelta}
                  </span>
                  <span className="text-xs text-ink-muted">
                    {formatDateTime(movement.createdAt)}
                    {movement.reason ? ` - ${movement.reason}` : ''}
                  </span>
                </li>
              ))}
            </ul>
          )}
        </section>
      </div>
    </div>
  );
}

export default AdminOrderDetailPage;

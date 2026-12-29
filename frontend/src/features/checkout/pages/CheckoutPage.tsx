import { useEffect, useRef, useState, type FormEvent } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { Price } from '../../../components/common/Price';
import { EmptyState, ErrorState } from '../../../components/common/States';
import { StoreFooter } from '../../../components/layout/StoreFooter';
import { StoreHeader } from '../../../components/layout/StoreHeader';
import { Alert } from '../../../components/ui/Alert';
import { messageForProblem, problemFromError } from '../../../lib/errors';
import { useAddresses } from '../../account/hooks/useAddresses';
import type { Address } from '../../account/model/types';
import { isBlockingAvailability, useCartQuery } from '../../cart/hooks/useCart';
import { ordersPath } from '../../orders/paths';
import { useCheckoutPreview, usePlaceOrder } from '../hooks/useCheckout';
import { newIdempotencyKey, type PlaceOrderInput } from '../model/types';
import type { PaymentMethod } from '../../orders/model/types';

function addressSummary(address: Address): string {
  return [
    address.line1,
    address.line2,
    address.city,
    address.district,
    address.province,
    address.postalCode,
  ]
    .filter(Boolean)
    .join(', ');
}

function AddressOption({
  name,
  address,
  checked,
  onChange,
}: {
  name: string;
  address: Address;
  checked: boolean;
  onChange: () => void;
}) {
  return (
    <label
      className={`flex cursor-pointer items-start gap-3 rounded-soft border p-3 text-sm transition-colors ${
        checked ? 'border-ink bg-white' : 'border-line bg-white/70'
      }`}
    >
      <input
        type="radio"
        name={name}
        value={address.id}
        checked={checked}
        onChange={onChange}
        className="mt-1 size-4 accent-ink"
      />
      <span className="flex flex-col gap-1">
        <span className="font-medium text-ink">
          {address.label ?? 'Address'}
          {address.isDefaultShipping ? ' (default shipping)' : ''}
          {address.isDefaultBilling ? ' (default billing)' : ''}
        </span>
        <span className="text-ink-muted">
          {address.recipientName} - {address.phone}
        </span>
        <span className="text-ink-muted">{addressSummary(address)}</span>
      </span>
    </label>
  );
}

export function CheckoutPage() {
  const navigate = useNavigate();
  const addresses = useAddresses();
  const cart = useCartQuery(true);
  const placeOrder = usePlaceOrder();

  const [shippingId, setShippingId] = useState<number | null>(null);
  const [billingSame, setBillingSame] = useState(true);
  const [billingId, setBillingId] = useState<number | null>(null);
  const [paymentMethod, setPaymentMethod] = useState<PaymentMethod>('COD');
  const [submitError, setSubmitError] = useState<string | null>(null);

  const addressList = addresses.data ?? [];
  const selectedShipping =
    addressList.find((item) => item.id === shippingId) ??
    addressList.find((item) => item.isDefaultShipping) ??
    addressList[0] ??
    null;
  const selectedBilling =
    addressList.find((item) => item.id === billingId) ??
    addressList.find((item) => item.isDefaultBilling) ??
    addressList[0] ??
    null;
  const effectiveShippingId = selectedShipping?.id ?? null;
  const effectiveBillingId = billingSame ? null : (selectedBilling?.id ?? null);
  const preview = useCheckoutPreview(effectiveShippingId, effectiveBillingId);

  const cartSignature = (cart.data?.items ?? [])
    .map((item) => `${item.variantId}:${item.quantity}`)
    .join(',');
  const payloadSignature = `${cartSignature}|${effectiveShippingId ?? 'none'}|${effectiveBillingId ?? 'same'}|${paymentMethod}`;

  // One idempotency key per distinct checkout payload: retries of the same
  // payload reuse it, while cart or address/method changes start a new attempt.
  const [idempotencyKey, setIdempotencyKey] = useState(() =>
    newIdempotencyKey('ORDER'),
  );
  const signatureRef = useRef(payloadSignature);
  useEffect(() => {
    if (signatureRef.current !== payloadSignature) {
      signatureRef.current = payloadSignature;
      setIdempotencyKey(newIdempotencyKey('ORDER'));
      setSubmitError(null);
    }
  }, [payloadSignature]);

  const hasBlockingLines =
    preview.data?.items.some((item) =>
      isBlockingAvailability(item.availability),
    ) ?? false;
  const hasInfoWarnings =
    !hasBlockingLines &&
    preview.data !== undefined &&
    preview.data.warnings.length > 0;
  const blocking =
    preview.data === undefined ||
    preview.data.items.length === 0 ||
    hasBlockingLines;

  const canPlace =
    effectiveShippingId !== null &&
    !blocking &&
    !preview.isError &&
    !preview.isPending &&
    !placeOrder.isPending &&
    (billingSame || selectedBilling !== null);

  const onPlaceOrder = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    if (!canPlace || effectiveShippingId === null) {
      return;
    }
    setSubmitError(null);
    const input: PlaceOrderInput = {
      shippingAddressId: effectiveShippingId,
      billingAddressId: effectiveBillingId,
      paymentMethod,
    };
    placeOrder.mutate(
      { input, idempotencyKey },
      {
        onSuccess: (order) => {
          if (order.paymentMethod === 'ONLINE' && order.payment?.redirectUrl) {
            if (order.payment.redirectUrl.startsWith('http')) {
              try {
                const target = new URL(order.payment.redirectUrl);
                navigate(`${target.pathname}${target.search}`);
                return;
              } catch {
                // fall through to the order detail link
              }
            } else {
              navigate(order.payment.redirectUrl);
              return;
            }
          }
          navigate(
            `${ordersPath}/${encodeURIComponent(order.orderNumber)}?placed=1`,
          );
        },
        onError: (error) => {
          setSubmitError(messageForProblem(problemFromError(error)));
        },
      },
    );
  };

  return (
    <div className="flex min-h-dvh flex-col bg-offwhite text-ink">
      <a
        href="#store-main"
        className="sr-only rounded-soft bg-ink px-4 py-2 text-white focus:not-sr-only focus:absolute focus:top-3 focus:left-3 focus:z-50"
      >
        Skip to content
      </a>
      <StoreHeader />
      <main
        id="store-main"
        className="mx-auto flex w-full max-w-5xl flex-1 flex-col gap-6 px-5 py-8 sm:px-8 sm:py-10"
      >
        <div>
          <p className="text-xs font-medium tracking-[0.16em] text-ink-muted uppercase">
            Secure checkout
          </p>
          <h1 className="mt-2 font-display text-3xl font-medium tracking-tight sm:text-4xl">
            Checkout
          </h1>
          <p className="mt-2 text-sm text-ink-muted">
            Totals are calculated by the store, never by your browser. Cash on
            delivery and online card payment (fake gateway locally) are
            available.
          </p>
        </div>

        {addresses.isPending ? (
          <div role="status" aria-live="polite" className="flex flex-col gap-3">
            <span className="sr-only">Loading checkout...</span>
            <div
              aria-hidden="true"
              className="h-40 animate-pulse rounded-soft border border-line bg-white/70"
            />
          </div>
        ) : addresses.isError ? (
          <ErrorState
            title="We couldn't load your addresses."
            onRetry={() => void addresses.refetch()}
            retrying={addresses.isFetching}
          />
        ) : addresses.data.length === 0 ? (
          <EmptyState
            title="Add a shipping address first"
            action={
              <Link
                to="/account/addresses"
                className="inline-flex min-h-touch items-center rounded-pill border border-ink bg-ink px-5 text-sm font-medium text-white"
              >
                Add an address
              </Link>
            }
          >
            We need a Sri Lankan delivery address before you can place an order.
          </EmptyState>
        ) : (
          <form
            onSubmit={onPlaceOrder}
            noValidate
            className="grid gap-6 lg:grid-cols-[1.4fr_1fr] lg:items-start"
          >
            <div className="flex flex-col gap-5">
              <section
                aria-labelledby="shipping-heading"
                className="flex flex-col gap-3 rounded-soft border border-line bg-white/85 p-5 shadow-sm"
              >
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <h2
                    id="shipping-heading"
                    className="font-display text-xl font-medium"
                  >
                    Shipping address
                  </h2>
                  <Link
                    to="/account/addresses"
                    className="inline-flex min-h-touch items-center text-sm font-medium text-ink underline decoration-line underline-offset-4 hover:decoration-ink"
                  >
                    Manage addresses
                  </Link>
                </div>
                <div
                  className="flex flex-col gap-2"
                  role="radiogroup"
                  aria-labelledby="shipping-heading"
                >
                  {addresses.data.map((address) => (
                    <AddressOption
                      key={address.id}
                      name="shipping-address"
                      address={address}
                      checked={effectiveShippingId === address.id}
                      onChange={() => setShippingId(address.id)}
                    />
                  ))}
                </div>
              </section>

              <section
                aria-labelledby="billing-heading"
                className="flex flex-col gap-3 rounded-soft border border-line bg-white/85 p-5 shadow-sm"
              >
                <h2
                  id="billing-heading"
                  className="font-display text-xl font-medium"
                >
                  Billing address
                </h2>
                <label className="inline-flex min-h-touch items-center gap-2 text-sm text-ink">
                  <input
                    type="checkbox"
                    checked={billingSame}
                    onChange={(event) => setBillingSame(event.target.checked)}
                    className="size-4 accent-ink"
                  />
                  Billing address is the same as shipping
                </label>
                {!billingSame ? (
                  <div
                    className="flex flex-col gap-2"
                    role="radiogroup"
                    aria-label="Billing address choices"
                  >
                    {addresses.data.map((address) => (
                      <AddressOption
                        key={address.id}
                        name="billing-address"
                        address={address}
                        checked={selectedBilling?.id === address.id}
                        onChange={() => setBillingId(address.id)}
                      />
                    ))}
                  </div>
                ) : null}
              </section>

              <section
                aria-labelledby="payment-heading"
                className="flex flex-col gap-3 rounded-soft border border-line bg-white/85 p-5 shadow-sm"
              >
                <h2
                  id="payment-heading"
                  className="font-display text-xl font-medium"
                >
                  Payment method
                </h2>
                <fieldset className="flex flex-col gap-2">
                  <legend className="sr-only">Choose how to pay</legend>
                  <label
                    className={`flex cursor-pointer items-start gap-3 rounded-soft border p-3 text-sm ${
                      paymentMethod === 'COD'
                        ? 'border-ink bg-white'
                        : 'border-line bg-white/70'
                    }`}
                  >
                    <input
                      type="radio"
                      name="payment-method"
                      value="COD"
                      checked={paymentMethod === 'COD'}
                      onChange={() => setPaymentMethod('COD')}
                      className="mt-1 size-4 accent-ink"
                    />
                    <span>
                      <span className="block font-medium text-ink">
                        Cash on delivery
                      </span>
                      <span className="block text-ink-muted">
                        Pay in cash when your order arrives. You can have at
                        most three open cash-on-delivery orders at a time.
                      </span>
                    </span>
                  </label>
                  <label
                    className={`flex cursor-pointer items-start gap-3 rounded-soft border p-3 text-sm ${
                      paymentMethod === 'ONLINE'
                        ? 'border-ink bg-white'
                        : 'border-line bg-white/70'
                    }`}
                  >
                    <input
                      type="radio"
                      name="payment-method"
                      value="ONLINE"
                      checked={paymentMethod === 'ONLINE'}
                      onChange={() => setPaymentMethod('ONLINE')}
                      className="mt-1 size-4 accent-ink"
                    />
                    <span>
                      <span className="block font-medium text-ink">
                        Online card payment
                      </span>
                      <span className="block text-ink-muted">
                        You will continue to the payment gateway. Stock is held
                        for a limited time while payment is confirmed.
                      </span>
                    </span>
                  </label>
                </fieldset>
              </section>
            </div>

            <aside
              aria-labelledby="checkout-summary-heading"
              className="flex flex-col gap-4 rounded-soft border border-line bg-white/90 p-5 shadow-sm lg:sticky lg:top-4"
            >
              <h2
                id="checkout-summary-heading"
                className="font-display text-xl font-medium"
              >
                Order summary
              </h2>

              {cart.isError ? (
                <Alert tone="error">
                  We couldn't refresh your bag. Please reload the page.
                </Alert>
              ) : preview.isPending ? (
                <div
                  role="status"
                  aria-live="polite"
                  className="flex flex-col gap-2"
                >
                  <span className="text-sm text-ink-muted">
                    Pricing your order...
                  </span>
                  <div
                    aria-hidden="true"
                    className="h-16 animate-pulse rounded-soft bg-offwhite"
                  />
                </div>
              ) : preview.isError ? (
                <Alert tone="error">
                  {messageForProblem(problemFromError(preview.error))}
                </Alert>
              ) : preview.data ? (
                <>
                  <ul className="flex flex-col gap-3">
                    {preview.data.items.map((item) => (
                      <li
                        key={item.variantId}
                        className="flex items-start justify-between gap-3 text-sm"
                      >
                        <span className="min-w-0">
                          <span className="block font-medium text-ink">
                            {item.productName}
                          </span>
                          <span className="block text-ink-muted">
                            {item.colorName} / {item.sizeLabel} x{' '}
                            {item.quantity}
                          </span>
                          {item.availability === 'LOW_STOCK' &&
                          !hasInfoWarnings ? (
                            <span className="block text-xs text-ink-muted">
                              Only {item.availableQuantity} left in stock.
                            </span>
                          ) : null}
                          {item.availability === 'INSUFFICIENT_STOCK' ||
                          item.availability === 'UNAVAILABLE' ? (
                            <span className="block text-xs font-medium text-ink">
                              {item.availability === 'UNAVAILABLE'
                                ? 'Unavailable - remove it in your bag.'
                                : `Only ${item.availableQuantity} available - update it in your bag.`}
                            </span>
                          ) : null}
                        </span>
                        <Price
                          amount={item.lineTotal}
                          currency={preview.data.currency}
                          className="shrink-0 font-medium"
                        />
                      </li>
                    ))}
                  </ul>

                  {hasBlockingLines ? (
                    <Alert tone="error">
                      {preview.data.warnings.length > 0 ? (
                        <ul className="list-disc pl-4">
                          {preview.data.warnings.map((warning) => (
                            <li key={warning}>{warning}</li>
                          ))}
                        </ul>
                      ) : (
                        <p>Some items need attention before checkout.</p>
                      )}
                      <Link
                        to="/cart"
                        className="mt-2 inline-flex min-h-touch items-center font-medium underline underline-offset-4"
                      >
                        Review your bag
                      </Link>
                    </Alert>
                  ) : hasInfoWarnings ? (
                    <Alert tone="info">
                      <ul className="list-disc pl-4">
                        {preview.data.warnings.map((warning) => (
                          <li key={warning}>{warning}</li>
                        ))}
                      </ul>
                    </Alert>
                  ) : null}

                  <dl className="flex flex-col gap-2 border-t border-line pt-3 text-sm">
                    <div className="flex justify-between gap-3">
                      <dt className="text-ink-muted">Subtotal</dt>
                      <dd>
                        <Price
                          amount={preview.data.subtotal}
                          currency={preview.data.currency}
                        />
                      </dd>
                    </div>
                    <div className="flex justify-between gap-3">
                      <dt className="text-ink-muted">Flat shipping</dt>
                      <dd>
                        <Price
                          amount={preview.data.shippingFee}
                          currency={preview.data.currency}
                        />
                      </dd>
                    </div>
                    <div className="flex justify-between gap-3">
                      <dt className="text-ink-muted">Tax</dt>
                      <dd>
                        <Price
                          amount={preview.data.taxTotal}
                          currency={preview.data.currency}
                        />
                      </dd>
                    </div>
                    {Number(preview.data.discountTotal) > 0 ? (
                      <div className="flex justify-between gap-3">
                        <dt className="text-ink-muted">Discount</dt>
                        <dd>
                          -{' '}
                          <Price
                            amount={preview.data.discountTotal}
                            currency={preview.data.currency}
                          />
                        </dd>
                      </div>
                    ) : null}
                    <div className="flex justify-between gap-3 border-t border-line pt-2 text-base font-medium">
                      <dt>Total</dt>
                      <dd>
                        <Price
                          amount={preview.data.grandTotal}
                          currency={preview.data.currency}
                        />
                      </dd>
                    </div>
                  </dl>
                </>
              ) : null}

              {submitError ? <Alert tone="error">{submitError}</Alert> : null}

              <button
                type="submit"
                disabled={!canPlace}
                className="inline-flex min-h-touch w-full items-center justify-center rounded-pill border border-ink bg-ink px-5 text-sm font-medium text-white hover:bg-ink/90 disabled:cursor-not-allowed disabled:opacity-60"
              >
                {placeOrder.isPending
                  ? 'Placing order...'
                  : paymentMethod === 'ONLINE'
                    ? 'Continue to payment'
                    : 'Place order'}
              </button>
              <p className="text-xs text-ink-muted">
                By placing your order you agree to the store's delivery terms.
                Retrying after a network error reuses the same checkout attempt.
              </p>
              <Link
                to="/cart"
                className="inline-flex min-h-touch items-center justify-center rounded-pill border border-line bg-white px-5 text-sm font-medium text-ink hover:bg-offwhite"
              >
                Back to bag
              </Link>
            </aside>
          </form>
        )}
      </main>
      <StoreFooter />
    </div>
  );
}

export default CheckoutPage;

import { useState } from 'react';
import { Link, useNavigate, useSearchParams } from 'react-router-dom';
import { Price } from '../../../components/common/Price';
import { EmptyState } from '../../../components/common/States';
import { StoreFooter } from '../../../components/layout/StoreFooter';
import { StoreHeader } from '../../../components/layout/StoreHeader';
import { Alert } from '../../../components/ui/Alert';
import { messageForProblem, problemFromError } from '../../../lib/errors';
import { NotFoundPage } from '../../catalog/pages/NotFoundPage';
import { useOrderQuery } from '../../orders/hooks/useOrders';
import { usePaymentConfig, useSimulateFakeGateway } from '../hooks/useCheckout';
import type { FakeGatewayOutcome } from '../model/types';

const outcomeLabels: Record<FakeGatewayOutcome, string> = {
  SUCCESS: 'Simulate successful payment',
  FAILED: 'Simulate declined payment',
  CANCELLED: 'Simulate customer cancellation',
};

/**
 * Route gate backed by the public payment capability flag. When the active
 * provider is not the fake adapter the route renders the storefront 404 and
 * never exposes the simulator page.
 */
export function FakeGatewayRoute() {
  const config = usePaymentConfig();
  if (config.isPending) {
    return (
      <div
        role="status"
        aria-live="polite"
        className="flex min-h-dvh items-center justify-center bg-offwhite px-5 text-sm text-ink-muted"
      >
        Checking payment provider...
      </div>
    );
  }
  if (config.isError || !config.data?.fakeGatewayEnabled) {
    return <NotFoundPage />;
  }
  return <FakeGatewayPage />;
}

/**
 * Local/test fake gateway page. It posts the selected outcome through the
 * authenticated simulator endpoint, which builds a signed PayHere-shaped
 * notification and runs it through the same webhook pipeline as production.
 */
export function FakeGatewayPage() {
  const [searchParams] = useSearchParams();
  const navigate = useNavigate();
  const orderNumber = searchParams.get('order') ?? '';
  const paymentReference = searchParams.get('payment') ?? '';
  const order = useOrderQuery(orderNumber || undefined);
  const simulate = useSimulateFakeGateway();
  const [error, setError] = useState<string | null>(null);

  const run = (outcome: FakeGatewayOutcome) => {
    if (!paymentReference) {
      setError('This payment session is missing its reference.');
      return;
    }
    setError(null);
    simulate.mutate(
      { paymentReference, outcome },
      {
        onSuccess: (result) => {
          navigate(
            `/checkout/result?order=${encodeURIComponent(result.orderNumber)}`,
          );
        },
        onError: (mutationError) =>
          setError(messageForProblem(problemFromError(mutationError))),
      },
    );
  };

  return (
    <div className="flex min-h-dvh flex-col bg-offwhite text-ink">
      <StoreHeader />
      <main
        id="store-main"
        className="mx-auto flex w-full max-w-3xl flex-1 flex-col gap-5 px-5 py-8 sm:px-8 sm:py-10"
      >
        <div>
          <p className="text-xs font-medium tracking-[0.16em] text-ink-muted uppercase">
            Local test gateway
          </p>
          <h1 className="mt-2 font-display text-3xl font-medium tracking-tight sm:text-4xl">
            Fake payment gateway
          </h1>
          <p className="mt-2 text-sm text-ink-muted">
            This local simulator stands in for the payment provider. Choose how
            the payment attempt should finish; a signed notification is sent
            through the store webhook.
          </p>
        </div>

        {!orderNumber || !paymentReference ? (
          <EmptyState
            title="No payment session"
            action={
              <Link
                to="/account/orders"
                className="inline-flex min-h-touch items-center rounded-pill border border-ink bg-ink px-5 text-sm font-medium text-white"
              >
                View your orders
              </Link>
            }
          >
            Open this page from an online order's payment redirect.
          </EmptyState>
        ) : (
          <section
            aria-labelledby="fake-gateway-summary"
            className="flex flex-col gap-4 rounded-soft border border-line bg-white/90 p-5 shadow-sm"
          >
            <h2
              id="fake-gateway-summary"
              className="font-display text-xl font-medium"
            >
              Payment for {orderNumber}
            </h2>
            {order.data ? (
              <div className="flex flex-wrap items-center justify-between gap-3 text-sm">
                <span className="text-ink-muted">
                  {order.data.items.length}{' '}
                  {order.data.items.length === 1 ? 'line' : 'lines'} -{' '}
                  {order.data.paymentMethod === 'ONLINE'
                    ? 'Online card payment'
                    : order.data.paymentMethod}
                </span>
                <Price
                  amount={order.data.grandTotal}
                  currency={order.data.currency}
                  className="text-lg font-medium"
                />
              </div>
            ) : order.isError ? (
              <Alert tone="error">
                We couldn't load this order's summary. You can still choose an
                outcome below.
              </Alert>
            ) : (
              <p role="status" className="text-sm text-ink-muted">
                Loading order summary...
              </p>
            )}
            <p className="text-xs text-ink-muted">
              Payment reference: {paymentReference}
            </p>

            {error ? <Alert tone="error">{error}</Alert> : null}

            <fieldset className="flex flex-col gap-2">
              <legend className="text-sm font-medium text-ink">
                Choose the payment outcome
              </legend>
              {(['SUCCESS', 'FAILED', 'CANCELLED'] as FakeGatewayOutcome[]).map(
                (outcome) => (
                  <button
                    key={outcome}
                    type="button"
                    onClick={() => run(outcome)}
                    disabled={simulate.isPending}
                    className={`inline-flex min-h-touch items-center justify-center rounded-pill px-5 text-sm font-medium disabled:opacity-60 ${
                      outcome === 'SUCCESS'
                        ? 'border border-ink bg-ink text-white hover:bg-ink/90'
                        : 'border border-line bg-white text-ink hover:bg-offwhite'
                    }`}
                  >
                    {simulate.isPending &&
                    simulate.variables?.outcome === outcome
                      ? 'Sending notification...'
                      : outcomeLabels[outcome]}
                  </button>
                ),
              )}
            </fieldset>
            <p className="text-xs leading-relaxed text-ink-muted">
              Locally, successful payments move the order to Processing.
              Declined payments leave it awaiting payment until the stock hold
              expires, and cancellations release the reserved stock immediately.
            </p>
          </section>
        )}
      </main>
      <StoreFooter />
    </div>
  );
}

export default FakeGatewayPage;

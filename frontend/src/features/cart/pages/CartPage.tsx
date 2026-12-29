import { useState } from 'react';
import { Link } from 'react-router-dom';
import { Price } from '../../../components/common/Price';
import { EmptyState, ErrorState } from '../../../components/common/States';
import { Alert } from '../../../components/ui/Alert';
import { StoreFooter } from '../../../components/layout/StoreFooter';
import { StoreHeader } from '../../../components/layout/StoreHeader';
import { messageForProblem, problemFromError } from '../../../lib/errors';
import {
  cartHasBlockingLines,
  useCartQuery,
  useRemoveCartItem,
  useUpdateCartItem,
} from '../hooks/useCart';

export function CartPage() {
  const cart = useCartQuery(true);
  const updateItem = useUpdateCartItem();
  const removeItem = useRemoveCartItem();
  const [actionError, setActionError] = useState<string | null>(null);

  const items = cart.data?.items ?? [];
  const blocking = cartHasBlockingLines(cart.data);

  const changeQuantity = (variantId: number, quantity: number) => {
    setActionError(null);
    updateItem.mutate(
      { variantId, quantity },
      {
        onError: (error) =>
          setActionError(messageForProblem(problemFromError(error))),
      },
    );
  };

  const remove = (variantId: number) => {
    setActionError(null);
    removeItem.mutate(variantId, {
      onError: (error) =>
        setActionError(messageForProblem(problemFromError(error))),
    });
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
            Shopping
          </p>
          <h1 className="mt-2 font-display text-3xl font-medium tracking-tight sm:text-4xl">
            Your bag
          </h1>
          <p className="mt-2 text-sm text-ink-muted">
            Prices and availability are always recalculated from the store.
          </p>
        </div>

        {actionError ? <Alert tone="error">{actionError}</Alert> : null}

        {cart.isPending ? (
          <div role="status" aria-live="polite" className="flex flex-col gap-3">
            <span className="sr-only">Loading your bag...</span>
            {Array.from({ length: 2 }, (_, index) => (
              <div
                key={index}
                aria-hidden="true"
                className="h-28 animate-pulse rounded-soft border border-line bg-white/70"
              />
            ))}
          </div>
        ) : cart.isError ? (
          <ErrorState
            title="We couldn't load your bag."
            onRetry={() => void cart.refetch()}
            retrying={cart.isFetching}
          />
        ) : items.length === 0 ? (
          <EmptyState
            title="Your bag is empty"
            action={
              <Link
                to="/shop"
                className="inline-flex min-h-touch items-center rounded-pill border border-ink bg-ink px-5 text-sm font-medium text-white"
              >
                Browse the shop
              </Link>
            }
          >
            Explore the collection and add a piece to get started.
          </EmptyState>
        ) : (
          <div className="grid gap-6 lg:grid-cols-[1.6fr_1fr] lg:items-start">
            <section aria-label="Bag items" className="flex flex-col gap-3">
              {items.map((item) => {
                const unavailable = item.availability === 'UNAVAILABLE';
                const insufficient = item.availability === 'INSUFFICIENT_STOCK';
                const maxQuantity = Math.max(
                  1,
                  Math.min(99, Math.max(item.availableQuantity, item.quantity)),
                );
                return (
                  <article
                    key={item.variantId}
                    className="flex flex-col gap-3 rounded-soft border border-line bg-white/90 p-4 shadow-sm sm:flex-row sm:items-start"
                  >
                    {item.imageUrl && item.productSlug ? (
                      <Link
                        to={`/product/${item.productSlug}`}
                        className="shrink-0"
                      >
                        <img
                          src={item.imageUrl}
                          alt={item.productName}
                          className="size-24 rounded-soft object-cover sm:size-28"
                        />
                      </Link>
                    ) : (
                      <div
                        aria-hidden="true"
                        className="size-24 shrink-0 rounded-soft bg-lilac/40 sm:size-28"
                      />
                    )}
                    <div className="flex min-w-0 flex-1 flex-col gap-2">
                      <div className="flex flex-wrap items-start justify-between gap-2">
                        <div>
                          {item.productSlug ? (
                            <Link
                              to={`/product/${item.productSlug}`}
                              className="font-medium text-ink underline decoration-line underline-offset-4 hover:decoration-ink"
                            >
                              {item.productName}
                            </Link>
                          ) : (
                            <p className="font-medium text-ink">
                              {item.productName}
                            </p>
                          )}
                          <p className="text-sm text-ink-muted">
                            {item.colorName} / {item.sizeLabel}
                            {item.variantSku ? ` - ${item.variantSku}` : ''}
                          </p>
                        </div>
                        <Price
                          amount={item.lineTotal}
                          currency={cart.data?.currency ?? 'LKR'}
                          className="font-medium"
                        />
                      </div>
                      <p className="text-sm text-ink-muted">
                        <Price
                          amount={item.unitPrice}
                          currency={cart.data?.currency ?? 'LKR'}
                        />{' '}
                        each
                      </p>

                      {item.availability === 'LOW_STOCK' ? (
                        <Alert tone="info">
                          Only {item.availableQuantity} left in stock.
                        </Alert>
                      ) : null}
                      {insufficient ? (
                        <Alert tone="error">
                          Only {item.availableQuantity} available for{' '}
                          {item.productName} ({item.colorName} /{' '}
                          {item.sizeLabel}). Reduce the quantity or remove this
                          line.
                        </Alert>
                      ) : null}
                      {unavailable ? (
                        <Alert tone="error">
                          {item.productName} ({item.colorName} /{' '}
                          {item.sizeLabel}) is no longer available. Remove this
                          line to continue.
                        </Alert>
                      ) : null}

                      <div className="flex flex-wrap items-end gap-3">
                        <div className="flex flex-col gap-1">
                          <label
                            htmlFor={`qty-${item.variantId}`}
                            className="text-xs font-medium text-ink-muted"
                          >
                            Quantity
                          </label>
                          <select
                            id={`qty-${item.variantId}`}
                            value={item.quantity}
                            disabled={unavailable || updateItem.isPending}
                            onChange={(event) =>
                              changeQuantity(
                                item.variantId,
                                Number(event.target.value),
                              )
                            }
                            className="min-h-touch rounded-pill border border-line bg-white px-4 text-sm text-ink disabled:opacity-60"
                          >
                            {Array.from(
                              { length: maxQuantity },
                              (_, index) => index + 1,
                            ).map((value) => (
                              <option key={value} value={value}>
                                {value}
                              </option>
                            ))}
                          </select>
                        </div>
                        <button
                          type="button"
                          onClick={() => remove(item.variantId)}
                          disabled={removeItem.isPending}
                          className="inline-flex min-h-touch items-center rounded-pill border border-line bg-white px-4 text-sm font-medium text-ink hover:bg-offwhite disabled:opacity-60"
                        >
                          Remove
                        </button>
                      </div>
                    </div>
                  </article>
                );
              })}
            </section>

            <aside
              aria-label="Order summary"
              className="flex flex-col gap-4 rounded-soft border border-line bg-white/90 p-5 shadow-sm"
            >
              <h2 className="font-display text-xl font-medium">Summary</h2>
              <div className="flex items-center justify-between text-sm">
                <span className="text-ink-muted">
                  Subtotal ({cart.data?.totalQuantity ?? 0}{' '}
                  {cart.data?.totalQuantity === 1 ? 'item' : 'items'})
                </span>
                <Price
                  amount={cart.data?.subtotal ?? '0.00'}
                  currency={cart.data?.currency ?? 'LKR'}
                  className="font-medium"
                />
              </div>
              <p className="text-xs text-ink-muted">
                Flat shipping is calculated at checkout. Taxes are zero.
              </p>
              {blocking ? (
                <Alert tone="error">
                  Remove or fix the highlighted lines before checkout.
                </Alert>
              ) : null}
              {blocking ? (
                <span
                  aria-disabled="true"
                  className="inline-flex min-h-touch items-center justify-center rounded-pill border border-ink bg-ink px-5 text-sm font-medium text-white opacity-60"
                >
                  Proceed to checkout
                </span>
              ) : (
                <Link
                  to="/checkout"
                  className="inline-flex min-h-touch items-center justify-center rounded-pill border border-ink bg-ink px-5 text-sm font-medium text-white"
                >
                  Proceed to checkout
                </Link>
              )}
              <Link
                to="/shop"
                className="inline-flex min-h-touch items-center justify-center rounded-pill border border-line bg-white px-5 text-sm font-medium text-ink"
              >
                Continue shopping
              </Link>
            </aside>
          </div>
        )}
      </main>
      <StoreFooter />
    </div>
  );
}

export default CartPage;

import { useEffect } from 'react';
import { Link } from 'react-router-dom';
import { Price } from '../../../components/common/Price';
import { useCartQuery } from '../hooks/useCart';

interface CartDrawerProps {
  open: boolean;
  onClose: () => void;
}

export function CartDrawer({ open, onClose }: CartDrawerProps) {
  const cart = useCartQuery(open);

  useEffect(() => {
    if (!open) {
      return;
    }
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape') {
        onClose();
      }
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [open, onClose]);

  if (!open) {
    return null;
  }

  const items = cart.data?.items ?? [];
  const warnings =
    cart.data?.items.filter(
      (item) =>
        item.availability === 'UNAVAILABLE' ||
        item.availability === 'INSUFFICIENT_STOCK',
    ) ?? [];

  return (
    <div className="fixed inset-0 z-50 flex justify-end">
      <button
        type="button"
        aria-label="Close bag"
        onClick={onClose}
        className="absolute inset-0 bg-ink/35"
      />
      <aside
        role="dialog"
        aria-modal="true"
        aria-labelledby="cart-drawer-title"
        className="relative flex h-full w-full max-w-md flex-col bg-offwhite shadow-xl"
      >
        <div className="flex items-center justify-between gap-3 border-b border-line px-5 py-4">
          <h2
            id="cart-drawer-title"
            className="font-display text-2xl font-medium"
          >
            Your bag
          </h2>
          <button
            type="button"
            onClick={onClose}
            autoFocus
            className="inline-flex min-h-touch items-center rounded-pill border border-line bg-white px-4 text-sm font-medium text-ink"
          >
            Close
          </button>
        </div>

        <div className="flex-1 overflow-y-auto px-5 py-4">
          {cart.isPending ? (
            <p role="status" className="text-sm text-ink-muted">
              Loading your bag...
            </p>
          ) : cart.isError ? (
            <p role="alert" className="text-sm text-ink">
              We couldn't load your bag just now.
            </p>
          ) : items.length === 0 ? (
            <div className="flex flex-col items-start gap-3">
              <p className="text-sm text-ink-muted">Your bag is empty.</p>
              <Link
                to="/shop"
                onClick={onClose}
                className="inline-flex min-h-touch items-center rounded-pill border border-ink bg-ink px-5 text-sm font-medium text-white"
              >
                Browse the shop
              </Link>
            </div>
          ) : (
            <div className="flex flex-col gap-4">
              {warnings.length > 0 ? (
                <div
                  role="alert"
                  className="rounded-soft border border-blush bg-blush/40 px-3 py-2 text-sm text-ink"
                >
                  Some lines need attention before checkout. Remove or update
                  unavailable items in your bag.
                </div>
              ) : null}
              <ul className="flex flex-col gap-3">
                {items.map((item) => (
                  <li
                    key={item.variantId}
                    className="flex items-start gap-3 rounded-soft border border-line bg-white/90 p-3"
                  >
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
                    <div className="min-w-0 flex-1">
                      <p className="truncate text-sm font-medium text-ink">
                        {item.productName}
                      </p>
                      <p className="text-xs text-ink-muted">
                        {item.colorName} / {item.sizeLabel} - Qty{' '}
                        {item.quantity}
                      </p>
                      {item.availability === 'LOW_STOCK' ? (
                        <p className="text-xs text-ink-muted">
                          Only {item.availableQuantity} left in stock.
                        </p>
                      ) : null}
                      {item.availability === 'INSUFFICIENT_STOCK' ? (
                        <p className="text-xs font-medium text-ink">
                          Only {item.availableQuantity} available - reduce
                          quantity in your bag.
                        </p>
                      ) : null}
                      {item.availability === 'UNAVAILABLE' ? (
                        <p className="text-xs font-medium text-ink">
                          This piece is no longer available - remove it in your
                          bag.
                        </p>
                      ) : null}
                    </div>
                    <Price
                      amount={item.lineTotal}
                      currency={cart.data?.currency ?? 'LKR'}
                      className="shrink-0 text-sm font-medium"
                    />
                  </li>
                ))}
              </ul>
            </div>
          )}
        </div>

        {items.length > 0 ? (
          <div className="border-t border-line px-5 py-4">
            <div className="mb-3 flex items-center justify-between text-sm">
              <span className="text-ink-muted">Subtotal</span>
              <Price
                amount={cart.data?.subtotal ?? '0.00'}
                currency={cart.data?.currency ?? 'LKR'}
                className="text-base font-medium"
              />
            </div>
            <div className="flex flex-wrap gap-2">
              <Link
                to="/cart"
                onClick={onClose}
                className="inline-flex min-h-touch flex-1 items-center justify-center rounded-pill border border-line bg-white px-4 text-sm font-medium text-ink"
              >
                View bag
              </Link>
              {warnings.length === 0 ? (
                <Link
                  to="/checkout"
                  onClick={onClose}
                  className="inline-flex min-h-touch flex-1 items-center justify-center rounded-pill border border-ink bg-ink px-4 text-sm font-medium text-white"
                >
                  Checkout
                </Link>
              ) : (
                <span
                  aria-disabled="true"
                  className="inline-flex min-h-touch flex-1 items-center justify-center rounded-pill border border-ink bg-ink px-4 text-sm font-medium text-white opacity-60"
                >
                  Checkout
                </span>
              )}
            </div>
          </div>
        ) : null}
      </aside>
    </div>
  );
}

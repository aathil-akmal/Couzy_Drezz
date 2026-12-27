import { useEffect, useState, type FormEvent, type ReactNode } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { Alert } from '../../../components/ui/Alert';
import { Pagination } from '../../../components/common/Pagination';
import { EmptyState, ErrorState } from '../../../components/common/States';
import { formatDateTime } from '../../../lib/formatters';
import {
  fieldErrorMap,
  messageForProblem,
  problemFromError,
} from '../../../lib/errors';
import {
  AdminCheckboxField,
  AdminInputField,
  AdminTextAreaField,
  adminButtonPrimary,
  adminButtonSecondary,
} from '../components/AdminFields';
import { adjustAdminInventory } from '../api/adminInventory';
import {
  useAdminInventory,
  useInventoryMovements,
} from '../hooks/useAdminInventory';
import type { InventoryViewResponse } from '../model/types';

type DialogState =
  | {
      kind: 'adjust';
      type: 'STOCK_IN' | 'ADJUSTMENT';
      item: InventoryViewResponse;
    }
  | { kind: 'ledger'; item: InventoryViewResponse }
  | null;

function variantLabel(item: InventoryViewResponse): string {
  return [item.colorName, item.sizeLabel].filter(Boolean).join(' · ') || '—';
}

export function AdminInventoryPage() {
  const queryClient = useQueryClient();
  const [queryInput, setQueryInput] = useState('');
  const [q, setQ] = useState('');
  const [lowStock, setLowStock] = useState(false);
  const [page, setPage] = useState(1);
  const [dialog, setDialog] = useState<DialogState>(null);

  const inventory = useAdminInventory({
    q: q || undefined,
    lowStock,
    page,
    pageSize: 10,
  });

  const applySearch = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    setQ(queryInput.trim());
    setPage(1);
  };

  const clearFilters = () => {
    setQueryInput('');
    setQ('');
    setLowStock(false);
    setPage(1);
  };

  return (
    <div className="flex flex-col gap-6">
      <div>
        <p className="text-xs font-medium tracking-[0.16em] text-ink-muted uppercase">
          Inventory
        </p>
        <h1 className="mt-2 font-display text-3xl font-medium tracking-tight sm:text-4xl">
          Stock
        </h1>
        <p className="mt-2 max-w-2xl text-sm text-ink-muted">
          Track on-hand, reserved and available quantities per variant. Stock in
          and adjustments are recorded in an append-only ledger.
        </p>
      </div>

      <form
        onSubmit={applySearch}
        className="flex flex-col gap-3 rounded-soft border border-line bg-white/85 p-4 shadow-sm sm:flex-row sm:items-end"
        aria-label="Inventory filters"
      >
        <div className="flex-1">
          <AdminInputField
            id="admin-inventory-search"
            label="Search inventory"
            value={queryInput}
            onChange={(event) => setQueryInput(event.target.value)}
            placeholder="SKU, product or variant"
          />
        </div>
        <div className="pb-1">
          <AdminCheckboxField
            id="admin-inventory-low-stock"
            label="Low stock only"
            checked={lowStock}
            onChange={(event) => {
              setLowStock(event.target.checked);
              setPage(1);
            }}
          />
        </div>
        <div className="flex flex-wrap gap-2">
          <button type="submit" className={adminButtonPrimary}>
            Apply
          </button>
          <button
            type="button"
            onClick={clearFilters}
            className={adminButtonSecondary}
          >
            Clear
          </button>
        </div>
      </form>

      {inventory.isPending ? (
        <p role="status" aria-live="polite" className="text-sm text-ink-muted">
          Loading inventory…
        </p>
      ) : inventory.isError ? (
        <ErrorState
          title="We couldn’t load inventory."
          onRetry={() => void inventory.refetch()}
          retrying={inventory.isFetching}
        />
      ) : inventory.data.items.length === 0 ? (
        <EmptyState title="No stock records match these filters">
          Try clearing the filters or searching by SKU.
        </EmptyState>
      ) : (
        <div className="overflow-x-auto rounded-soft border border-line bg-white/85 shadow-sm">
          <table className="w-full min-w-[920px] text-left text-sm">
            <thead className="border-b border-line bg-offwhite/70 text-xs tracking-[0.12em] text-ink-muted uppercase">
              <tr>
                <th scope="col" className="px-4 py-3">
                  Product / SKU
                </th>
                <th scope="col" className="px-4 py-3">
                  Variant
                </th>
                <th scope="col" className="px-4 py-3">
                  On hand
                </th>
                <th scope="col" className="px-4 py-3">
                  Reserved
                </th>
                <th scope="col" className="px-4 py-3">
                  Available
                </th>
                <th scope="col" className="px-4 py-3">
                  Low stock
                </th>
                <th scope="col" className="px-4 py-3">
                  Updated
                </th>
                <th scope="col" className="px-4 py-3">
                  Actions
                </th>
              </tr>
            </thead>
            <tbody className="divide-y divide-line">
              {inventory.data.items.map((item) => (
                <tr key={item.variantId}>
                  <td className="px-4 py-3">
                    <p className="font-medium text-ink">
                      {item.productName ?? '—'}
                    </p>
                    <p className="font-mono text-xs text-ink-muted">
                      {item.sku}
                    </p>
                  </td>
                  <td className="px-4 py-3 text-ink-muted">
                    {variantLabel(item)}
                  </td>
                  <td className="px-4 py-3">{item.quantityOnHand}</td>
                  <td className="px-4 py-3">{item.quantityReserved}</td>
                  <td className="px-4 py-3 font-medium">
                    {item.availableQuantity}
                  </td>
                  <td className="px-4 py-3">
                    <span
                      className={`inline-flex rounded-pill px-2.5 py-1 text-xs font-medium ${
                        item.lowStock
                          ? 'bg-butter/80 text-ink'
                          : 'bg-sage/60 text-ink'
                      }`}
                    >
                      {item.lowStock
                        ? `Low (≤ ${item.lowStockThreshold})`
                        : `OK (> ${item.lowStockThreshold})`}
                    </span>
                  </td>
                  <td className="px-4 py-3 text-xs text-ink-muted">
                    {formatDateTime(item.updatedAt)}
                  </td>
                  <td className="px-4 py-3">
                    <div className="flex flex-wrap items-center gap-2">
                      <button
                        type="button"
                        onClick={() =>
                          setDialog({ kind: 'adjust', type: 'STOCK_IN', item })
                        }
                        aria-label={`Stock in ${item.sku}`}
                        className={adminButtonPrimary}
                      >
                        Stock in
                      </button>
                      <button
                        type="button"
                        onClick={() =>
                          setDialog({
                            kind: 'adjust',
                            type: 'ADJUSTMENT',
                            item,
                          })
                        }
                        aria-label={`Adjust ${item.sku}`}
                        className={adminButtonSecondary}
                      >
                        Adjust
                      </button>
                      <button
                        type="button"
                        onClick={() => setDialog({ kind: 'ledger', item })}
                        aria-label={`Ledger ${item.sku}`}
                        className={adminButtonSecondary}
                      >
                        Ledger
                      </button>
                    </div>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}

      {inventory.data ? (
        <Pagination
          page={inventory.data.page}
          totalPages={inventory.data.totalPages}
          onPageChange={setPage}
        />
      ) : null}

      {dialog?.kind === 'adjust' ? (
        <InventoryAdjustmentDialog
          item={dialog.item}
          type={dialog.type}
          onClose={() => setDialog(null)}
          onDone={() => {
            setDialog(null);
            void queryClient.invalidateQueries({ queryKey: ['admin'] });
          }}
        />
      ) : null}

      {dialog?.kind === 'ledger' ? (
        <InventoryLedgerDialog
          item={dialog.item}
          onClose={() => setDialog(null)}
        />
      ) : null}
    </div>
  );
}

function ModalFrame({
  titleId,
  title,
  onClose,
  children,
}: {
  titleId: string;
  title: string;
  onClose: () => void;
  children: ReactNode;
}) {
  useEffect(() => {
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape') {
        onClose();
      }
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [onClose]);

  return (
    <div className="fixed inset-0 z-50 flex items-end justify-center bg-ink/45 p-3 sm:items-center sm:p-6">
      <div
        role="dialog"
        aria-modal="true"
        aria-labelledby={titleId}
        className="max-h-[90dvh] w-full max-w-xl overflow-y-auto rounded-soft border border-line bg-offwhite p-5 shadow-xl sm:p-6"
      >
        <div className="mb-4 flex items-start justify-between gap-3">
          <h2 id={titleId} className="font-display text-2xl font-medium">
            {title}
          </h2>
          <button
            type="button"
            onClick={onClose}
            className={adminButtonSecondary}
          >
            Close
          </button>
        </div>
        {children}
      </div>
    </div>
  );
}

function InventoryAdjustmentDialog({
  item,
  type,
  onClose,
  onDone,
}: {
  item: InventoryViewResponse;
  type: 'STOCK_IN' | 'ADJUSTMENT';
  onClose: () => void;
  onDone: () => void;
}) {
  const isStockIn = type === 'STOCK_IN';
  const [amount, setAmount] = useState('');
  const [reason, setReason] = useState('');
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [formError, setFormError] = useState<string | null>(null);

  const adjust = useMutation({
    mutationFn: () => {
      const delta = Number.parseInt(amount, 10);
      const clientErrors: Record<string, string> = {};
      if (!Number.isFinite(delta) || !Number.isInteger(delta)) {
        clientErrors[isStockIn ? 'quantity' : 'onHandDelta'] = isStockIn
          ? 'Enter a whole number of 1 or more.'
          : 'Enter a non-zero whole number.';
      } else if (isStockIn && delta <= 0) {
        clientErrors['quantity'] = 'Stock in must be 1 or more.';
      } else if (!isStockIn && delta === 0) {
        clientErrors['onHandDelta'] = 'Adjustment must not be zero.';
      }
      if (!isStockIn && !reason.trim()) {
        clientErrors['reason'] = 'Reason is required for an adjustment.';
      }
      if (Object.keys(clientErrors).length > 0) {
        setErrors(clientErrors);
        return Promise.reject(new Error('client-validation'));
      }
      setErrors({});
      return adjustAdminInventory({
        variantId: item.variantId,
        type,
        onHandDelta: delta,
        reason: reason.trim() || undefined,
      });
    },
    onSuccess: () => {
      setFormError(null);
      onDone();
    },
    onError: (error) => {
      if (error instanceof Error && error.message === 'client-validation') {
        setFormError(null);
        return;
      }
      const problem = problemFromError(error);
      const fields = fieldErrorMap(problem);
      setErrors(fields);
      setFormError(
        Object.keys(fields).length > 0 ? null : messageForProblem(problem),
      );
    },
  });

  const onSubmit = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    setFormError(null);
    adjust.mutate();
  };

  return (
    <ModalFrame
      titleId="inventory-adjust-title"
      title={isStockIn ? 'Stock in' : 'Adjust stock'}
      onClose={onClose}
    >
      <p className="mb-4 text-sm text-ink-muted">
        {item.productName ?? 'Variant'} · {variantLabel(item)} ·{' '}
        <span className="font-mono">{item.sku}</span>
      </p>
      <p className="mb-4 text-sm text-ink-muted">
        On hand {item.quantityOnHand} · reserved {item.quantityReserved} ·
        available {item.availableQuantity}
      </p>
      <form onSubmit={onSubmit} noValidate className="flex flex-col gap-4">
        {formError ? <Alert tone="error">{formError}</Alert> : null}
        <AdminInputField
          id="inventory-adjust-amount"
          label={isStockIn ? 'Quantity to add' : 'Change in on-hand stock'}
          type="number"
          inputMode="numeric"
          step="1"
          min={isStockIn ? 1 : undefined}
          value={amount}
          autoFocus
          onChange={(event) => setAmount(event.target.value)}
          error={errors[isStockIn ? 'quantity' : 'onHandDelta']}
          hint={
            isStockIn
              ? 'Positive whole number.'
              : 'Use a negative number to reduce on-hand stock.'
          }
        />
        <AdminTextAreaField
          id="inventory-adjust-reason"
          label={isStockIn ? 'Reason (optional)' : 'Reason'}
          value={reason}
          onChange={(event) => setReason(event.target.value)}
          error={errors['reason']}
        />
        <div className="flex flex-wrap gap-2">
          <button
            type="submit"
            disabled={adjust.isPending}
            className={adminButtonPrimary}
          >
            {adjust.isPending
              ? 'Saving…'
              : isStockIn
                ? 'Record stock in'
                : 'Apply adjustment'}
          </button>
          <button
            type="button"
            onClick={onClose}
            className={adminButtonSecondary}
          >
            Cancel
          </button>
        </div>
      </form>
    </ModalFrame>
  );
}

function InventoryLedgerDialog({
  item,
  onClose,
}: {
  item: InventoryViewResponse;
  onClose: () => void;
}) {
  const [page, setPage] = useState(1);
  const movements = useInventoryMovements(item.variantId, page);

  return (
    <ModalFrame
      titleId="inventory-ledger-title"
      title="Stock ledger"
      onClose={onClose}
    >
      <p className="mb-4 text-sm text-ink-muted">
        {item.productName ?? 'Variant'} · {variantLabel(item)} ·{' '}
        <span className="font-mono">{item.sku}</span>
      </p>
      {movements.isPending ? (
        <p role="status" className="text-sm text-ink-muted">
          Loading movements…
        </p>
      ) : movements.isError ? (
        <ErrorState
          title="We couldn’t load the ledger."
          onRetry={() => void movements.refetch()}
          retrying={movements.isFetching}
        />
      ) : movements.data.items.length === 0 ? (
        <EmptyState title="No movements yet">
          Stock in or adjust this variant to start the ledger.
        </EmptyState>
      ) : (
        <>
          <ul className="flex flex-col divide-y divide-line rounded-soft border border-line bg-white">
            {movements.data.items.map((movement) => (
              <li key={movement.id} className="flex flex-col gap-1 p-3 text-sm">
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <span className="font-medium text-ink">{movement.type}</span>
                  <span className="text-xs text-ink-muted">
                    {formatDateTime(movement.createdAt)}
                  </span>
                </div>
                <div className="flex flex-wrap gap-x-4 gap-y-1 text-ink-muted">
                  <span>
                    On hand:{' '}
                    <span className="font-medium text-ink">
                      {movement.onHandDelta > 0 ? '+' : ''}
                      {movement.onHandDelta}
                    </span>
                  </span>
                  <span>Reserved: {movement.reservedDelta}</span>
                  {movement.orderId !== null ? (
                    <span>Order #{movement.orderId}</span>
                  ) : null}
                </div>
                {movement.reason ? (
                  <p className="text-ink-muted">{movement.reason}</p>
                ) : null}
              </li>
            ))}
          </ul>
          <div className="mt-4">
            <Pagination
              page={movements.data.page}
              totalPages={movements.data.totalPages}
              onPageChange={setPage}
            />
          </div>
        </>
      )}
    </ModalFrame>
  );
}

export default AdminInventoryPage;

import { useState, type FormEvent } from 'react';
import { Alert } from '../../../../components/ui/Alert';
import { messageForProblem, problemFromError } from '../../../../lib/errors';
import { AdminModal } from '../../components/AdminModal';
import {
  AdminCheckboxField,
  AdminInputField,
  AdminTextAreaField,
  adminButtonDanger,
  adminButtonPrimary,
  adminButtonSecondary,
} from '../../components/AdminFields';
import {
  useCancelAdminOrder,
  useDeliverAdminOrder,
  useShipAdminOrder,
} from '../hooks/useAdminOrders';
import type { AdminOrderDetail } from '../model/types';

type ActionDialog =
  | { kind: 'ship' }
  | { kind: 'deliver' }
  | { kind: 'cancel'; refusedCod: boolean }
  | null;

interface AdminOrderActionsProps {
  detail: AdminOrderDetail;
}

/**
 * Admin fulfilment action panel (Section 7.14): ship PROCESSING orders, deliver
 * SHIPPED orders (COD requires cash confirmation), cancel before shipment and
 * record the refused-COD-door exception. Buttons render only for allowed states.
 */
export function AdminOrderActions({ detail }: AdminOrderActionsProps) {
  const [dialog, setDialog] = useState<ActionDialog>(null);
  const [notice, setNotice] = useState<string | null>(null);

  const orderNumber = detail.orderNumber;
  const canShip = detail.status === 'PROCESSING';
  const canDeliver = detail.status === 'SHIPPED';
  const canCancel =
    detail.status === 'AWAITING_PAYMENT' || detail.status === 'PROCESSING';
  const canRecordRefusedCod =
    detail.status === 'SHIPPED' && detail.paymentMethod === 'COD';

  const closeDialog = () => setDialog(null);
  const finish = (message: string) => {
    setDialog(null);
    setNotice(message);
  };

  const paidOnline = (() => {
    const payment = detail.payments.find(
      (attempt) => attempt.status === 'PAID',
    );
    return detail.paymentMethod === 'ONLINE' && payment !== undefined;
  })();

  return (
    <section
      aria-labelledby="admin-order-actions-heading"
      className="flex flex-col gap-3 rounded-soft border border-line bg-white/85 p-5 shadow-sm"
    >
      <h2
        id="admin-order-actions-heading"
        className="font-display text-xl font-medium"
      >
        Order actions
      </h2>
      {notice ? <Alert tone="success">{notice}</Alert> : null}

      {canShip || canDeliver || canCancel || canRecordRefusedCod ? (
        <div className="flex flex-wrap gap-2">
          {canShip ? (
            <button
              type="button"
              onClick={() => {
                setNotice(null);
                setDialog({ kind: 'ship' });
              }}
              className={adminButtonPrimary}
            >
              Ship order
            </button>
          ) : null}
          {canDeliver ? (
            <button
              type="button"
              onClick={() => {
                setNotice(null);
                setDialog({ kind: 'deliver' });
              }}
              className={adminButtonPrimary}
            >
              Mark as delivered
            </button>
          ) : null}
          {canCancel ? (
            <button
              type="button"
              onClick={() => {
                setNotice(null);
                setDialog({ kind: 'cancel', refusedCod: false });
              }}
              className={adminButtonDanger}
            >
              Cancel order
            </button>
          ) : null}
          {canRecordRefusedCod ? (
            <button
              type="button"
              onClick={() => {
                setNotice(null);
                setDialog({ kind: 'cancel', refusedCod: true });
              }}
              className={adminButtonDanger}
            >
              Record refused COD
            </button>
          ) : null}
        </div>
      ) : (
        <p className="text-sm text-ink-muted">
          {detail.status === 'DELIVERED'
            ? 'This order has been delivered. No further fulfilment actions are available.'
            : 'This order has been cancelled. No further fulfilment actions are available.'}
        </p>
      )}

      {canDeliver ? (
        <p className="text-xs text-ink-muted">
          {detail.paymentMethod === 'COD'
            ? 'Confirm that cash was collected before marking a cash-on-delivery order as delivered.'
            : 'Delivery completes this paid online order.'}
        </p>
      ) : null}

      {dialog?.kind === 'ship' ? (
        <ShipOrderDialog
          orderNumber={orderNumber}
          onClose={closeDialog}
          onDone={() =>
            finish(
              'Order marked as shipped. Reserved stock has been converted to a sale.',
            )
          }
        />
      ) : null}
      {dialog?.kind === 'deliver' ? (
        <DeliverOrderDialog
          orderNumber={orderNumber}
          paymentMethod={detail.paymentMethod}
          onClose={closeDialog}
          onDone={() =>
            finish(
              detail.paymentMethod === 'COD'
                ? 'Order marked as delivered and cash payment recorded as paid.'
                : 'Order marked as delivered.',
            )
          }
        />
      ) : null}
      {dialog?.kind === 'cancel' ? (
        <CancelOrderDialog
          orderNumber={orderNumber}
          refusedCod={dialog.refusedCod}
          paymentMethod={detail.paymentMethod}
          paidOnline={paidOnline}
          onClose={closeDialog}
          onDone={() =>
            finish(
              dialog.refusedCod
                ? 'Refused cash-on-delivery parcel recorded. The order is cancelled and stock returned.'
                : paidOnline
                  ? 'Order cancelled, reserved stock released and a refund has been started.'
                  : 'Order cancelled and reserved stock released.',
            )
          }
        />
      ) : null}
    </section>
  );
}

function ShipOrderDialog({
  orderNumber,
  onClose,
  onDone,
}: {
  orderNumber: string;
  onClose: () => void;
  onDone: () => void;
}) {
  const ship = useShipAdminOrder(orderNumber);
  const [carrier, setCarrier] = useState('');
  const [trackingNumber, setTrackingNumber] = useState('');
  const [trackingUrl, setTrackingUrl] = useState('');
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [formError, setFormError] = useState<string | null>(null);

  const onSubmit = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    const nextErrors: Record<string, string> = {};
    if (carrier.trim() === '') {
      nextErrors['carrier'] = 'Carrier is required.';
    }
    if (trackingNumber.trim() === '') {
      nextErrors['trackingNumber'] = 'Tracking number is required.';
    }
    setErrors(nextErrors);
    if (Object.keys(nextErrors).length > 0) {
      return;
    }
    setFormError(null);
    ship.mutate(
      { carrier, trackingNumber, trackingUrl },
      {
        onSuccess: onDone,
        onError: (error) =>
          setFormError(messageForProblem(problemFromError(error))),
      },
    );
  };

  return (
    <AdminModal
      titleId="admin-ship-title"
      title="Ship order"
      onClose={onClose}
      closeDisabled={ship.isPending}
    >
      <p className="mb-4 text-sm text-ink-muted">
        Enter the carrier and tracking details. Shipping converts this order’s
        reserved stock into a sale.
      </p>
      <form onSubmit={onSubmit} noValidate className="flex flex-col gap-4">
        {formError ? <Alert tone="error">{formError}</Alert> : null}
        <AdminInputField
          id="admin-ship-carrier"
          label="Carrier"
          value={carrier}
          autoFocus
          maxLength={80}
          onChange={(event) => setCarrier(event.target.value)}
          error={errors['carrier']}
        />
        <AdminInputField
          id="admin-ship-tracking-number"
          label="Tracking number"
          value={trackingNumber}
          maxLength={100}
          onChange={(event) => setTrackingNumber(event.target.value)}
          error={errors['trackingNumber']}
        />
        <AdminInputField
          id="admin-ship-tracking-url"
          label="Tracking URL (optional)"
          type="url"
          value={trackingUrl}
          maxLength={500}
          placeholder="https://"
          onChange={(event) => setTrackingUrl(event.target.value)}
          error={errors['trackingUrl']}
        />
        <div className="flex flex-wrap gap-2">
          <button
            type="submit"
            disabled={ship.isPending}
            className={adminButtonPrimary}
          >
            {ship.isPending ? 'Shipping…' : 'Confirm shipment'}
          </button>
          <button
            type="button"
            onClick={onClose}
            disabled={ship.isPending}
            className={adminButtonSecondary}
          >
            Not yet
          </button>
        </div>
      </form>
    </AdminModal>
  );
}

function DeliverOrderDialog({
  orderNumber,
  paymentMethod,
  onClose,
  onDone,
}: {
  orderNumber: string;
  paymentMethod: AdminOrderDetail['paymentMethod'];
  onClose: () => void;
  onDone: () => void;
}) {
  const deliver = useDeliverAdminOrder(orderNumber);
  const isCod = paymentMethod === 'COD';
  const [codCollected, setCodCollected] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);

  const onSubmit = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    if (isCod && !codCollected) {
      setFormError(
        'Confirm that cash was collected before marking this order delivered.',
      );
      return;
    }
    setFormError(null);
    deliver.mutate(isCod ? { codCollected: true } : {}, {
      onSuccess: onDone,
      onError: (error) =>
        setFormError(messageForProblem(problemFromError(error))),
    });
  };

  return (
    <AdminModal
      titleId="admin-deliver-title"
      title="Mark as delivered"
      onClose={onClose}
      closeDisabled={deliver.isPending}
    >
      <form onSubmit={onSubmit} noValidate className="flex flex-col gap-4">
        <p className="text-sm text-ink-muted">
          {isCod
            ? 'This is a cash-on-delivery order. Delivery records the cash payment as paid.'
            : 'This online order is already paid. Delivery completes the order.'}
        </p>
        {formError ? <Alert tone="error">{formError}</Alert> : null}
        {isCod ? (
          <div className="flex flex-col gap-1">
            <AdminCheckboxField
              id="admin-deliver-cod-collected"
              label="Cash collected from customer"
              checked={codCollected}
              onChange={(event) => setCodCollected(event.target.checked)}
            />
            {!codCollected ? (
              <p className="text-xs text-ink-muted">
                Tick this box to confirm the customer paid cash on delivery.
              </p>
            ) : null}
          </div>
        ) : null}
        <div className="flex flex-wrap gap-2">
          <button
            type="submit"
            disabled={deliver.isPending || (isCod && !codCollected)}
            className={adminButtonPrimary}
          >
            {deliver.isPending ? 'Delivering…' : 'Confirm delivery'}
          </button>
          <button
            type="button"
            onClick={onClose}
            disabled={deliver.isPending}
            className={adminButtonSecondary}
          >
            Not yet
          </button>
        </div>
      </form>
    </AdminModal>
  );
}

function CancelOrderDialog({
  orderNumber,
  refusedCod,
  paymentMethod,
  paidOnline,
  onClose,
  onDone,
}: {
  orderNumber: string;
  refusedCod: boolean;
  paymentMethod: AdminOrderDetail['paymentMethod'];
  paidOnline: boolean;
  onClose: () => void;
  onDone: () => void;
}) {
  const cancel = useCancelAdminOrder(orderNumber);
  const [reason, setReason] = useState('');
  const [error, setError] = useState<string | undefined>(undefined);
  const [formError, setFormError] = useState<string | null>(null);
  const title = refusedCod ? 'Record refused COD' : 'Cancel order';

  const onSubmit = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    if (reason.trim() === '') {
      setError('Reason is required.');
      return;
    }
    setError(undefined);
    setFormError(null);
    cancel.mutate(refusedCod ? { reason, refusedCod: true } : { reason }, {
      onSuccess: onDone,
      onError: (failure) =>
        setFormError(messageForProblem(problemFromError(failure))),
    });
  };

  return (
    <AdminModal
      titleId="admin-cancel-title"
      title={title}
      onClose={onClose}
      closeDisabled={cancel.isPending}
    >
      <p className="mb-4 text-sm text-ink-muted">
        {refusedCod
          ? 'This records a cash-on-delivery parcel refused at the door. The order is cancelled and its stock is returned.'
          : paidOnline
            ? 'The order is cancelled, reserved stock is released and a full refund is started for the online payment.'
            : paymentMethod === 'COD'
              ? 'The order is cancelled, reserved stock is released and the cash-on-delivery payment is cancelled.'
              : 'The order is cancelled and its reserved stock is released.'}
      </p>
      <form onSubmit={onSubmit} noValidate className="flex flex-col gap-4">
        {formError ? <Alert tone="error">{formError}</Alert> : null}
        <AdminTextAreaField
          id="admin-cancel-reason"
          label="Reason"
          value={reason}
          autoFocus
          maxLength={500}
          rows={3}
          onChange={(event) => setReason(event.target.value)}
          error={error}
        />
        <div className="flex flex-wrap gap-2">
          <button
            type="submit"
            disabled={cancel.isPending}
            className={adminButtonPrimary}
          >
            {cancel.isPending
              ? refusedCod
                ? 'Recording…'
                : 'Cancelling…'
              : refusedCod
                ? 'Confirm refused COD'
                : 'Confirm cancellation'}
          </button>
          <button
            type="button"
            onClick={onClose}
            disabled={cancel.isPending}
            className={adminButtonSecondary}
          >
            Keep order
          </button>
        </div>
      </form>
    </AdminModal>
  );
}

export default AdminOrderActions;

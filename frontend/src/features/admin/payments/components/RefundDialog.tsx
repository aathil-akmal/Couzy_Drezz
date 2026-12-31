import { useState, type FormEvent } from 'react';
import { Price } from '../../../../components/common/Price';
import { Alert } from '../../../../components/ui/Alert';
import { messageForProblem, problemFromError } from '../../../../lib/errors';
import { newIdempotencyKey } from '../../../checkout/model/types';
import { AdminModal } from '../../components/AdminModal';
import {
  AdminTextAreaField,
  adminButtonPrimary,
  adminButtonSecondary,
} from '../../components/AdminFields';
import { useRequestRefund } from '../hooks/useAdminPayments';
import type { AdminPaymentDetail, RefundSummary } from '../model/types';

interface RefundDialogProps {
  payment: AdminPaymentDetail;
  onClose: () => void;
  onDone: (refund: RefundSummary) => void;
}

/**
 * Refund request dialog (Sections 7.15 and 9.6). The Idempotency-Key is
 * generated once when the dialog opens and reused for retries while it stays
 * open, so a timeout or failed attempt cannot start a duplicate refund.
 */
export function RefundDialog({ payment, onClose, onDone }: RefundDialogProps) {
  const requestRefund = useRequestRefund(payment.id);
  const [idempotencyKey] = useState(() => newIdempotencyKey('REFUND'));
  const [reason, setReason] = useState('');
  const [note, setNote] = useState('');
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [formError, setFormError] = useState<string | null>(null);
  const isCod = payment.provider === 'COD';

  const onSubmit = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    const nextErrors: Record<string, string> = {};
    if (reason.trim() === '') {
      nextErrors['reason'] = 'Reason is required.';
    }
    if (isCod && note.trim() === '') {
      nextErrors['note'] =
        'A note is required when recording a cash-on-delivery refund offline.';
    }
    setErrors(nextErrors);
    if (Object.keys(nextErrors).length > 0) {
      return;
    }
    setFormError(null);
    requestRefund.mutate(
      { reason, note, idempotencyKey },
      {
        onSuccess: (refund) => onDone(refund),
        onError: (error) =>
          setFormError(messageForProblem(problemFromError(error))),
      },
    );
  };

  return (
    <AdminModal
      titleId="admin-refund-title"
      title={`Refund payment #${payment.id}`}
      onClose={onClose}
      closeDisabled={requestRefund.isPending}
    >
      <div className="mb-4 flex flex-col gap-1 text-sm text-ink-muted">
        <p>
          Full refund of{' '}
          <Price amount={payment.amount} currency={payment.currency} /> to the
          original payment method.
        </p>
        {isCod ? (
          <p>
            This payment was collected in cash. Recording the refund marks it as
            refunded offline and requires a note describing how the cash was
            returned.
          </p>
        ) : (
          <p>
            Partial refunds are not supported. If the refund attempt fails or
            times out, retrying in this dialog reuses the same request key.
          </p>
        )}
      </div>
      <form onSubmit={onSubmit} noValidate className="flex flex-col gap-4">
        {formError ? <Alert tone="error">{formError}</Alert> : null}
        <AdminTextAreaField
          id="admin-refund-reason"
          label="Reason"
          value={reason}
          autoFocus
          maxLength={500}
          rows={3}
          onChange={(event) => setReason(event.target.value)}
          error={errors['reason']}
        />
        <AdminTextAreaField
          id="admin-refund-note"
          label={isCod ? 'Offline refund note' : 'Note (optional)'}
          value={note}
          maxLength={500}
          rows={2}
          onChange={(event) => setNote(event.target.value)}
          error={errors['note']}
        />
        <div className="flex flex-wrap gap-2">
          <button
            type="submit"
            disabled={requestRefund.isPending}
            className={adminButtonPrimary}
          >
            {requestRefund.isPending ? 'Requesting refund…' : 'Request refund'}
          </button>
          <button
            type="button"
            onClick={onClose}
            disabled={requestRefund.isPending}
            className={adminButtonSecondary}
          >
            Not now
          </button>
        </div>
      </form>
    </AdminModal>
  );
}

export default RefundDialog;

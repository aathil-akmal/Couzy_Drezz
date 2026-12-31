import { useState } from 'react';
import { Alert } from '../../../../components/ui/Alert';
import { messageForProblem, problemFromError } from '../../../../lib/errors';
import { usePaymentConfig } from '../../../checkout/hooks/useCheckout';
import { adminButtonSecondary } from '../../components/AdminFields';
import {
  confirmFakeRefund,
  scriptFakePaymentStatus,
  scriptFakeRefundOutcome,
  type FakePaymentStatusOutcome,
  type FakeRefundOutcome,
} from '../api/fakeGatewayControls';

const REFUND_OUTCOMES: readonly FakeRefundOutcome[] = [
  'ACCEPTED',
  'CONFIRMED',
  'REJECTED',
  'TIMEOUT',
];

const PAYMENT_STATUSES: readonly FakePaymentStatusOutcome[] = [
  'PAID',
  'FAILED',
  'CANCELLED',
  'PENDING',
];

type ControlAction =
  | { kind: 'refund-outcome'; outcome: FakeRefundOutcome }
  | { kind: 'refund-confirm' }
  | { kind: 'payment-status'; outcome: FakePaymentStatusOutcome };

interface FakeGatewayControlsPanelProps {
  provider: string;
  providerReference: string | null;
}

/**
 * Dev-only fake-gateway controls for the admin payment and refund detail pages
 * (Section 9.10). The panel is absent unless GET /payments/config reports the
 * fake adapter and the payment carries a fake provider reference, so a real
 * provider never renders these controls at all.
 */
export function FakeGatewayControlsPanel({
  provider,
  providerReference,
}: FakeGatewayControlsPanelProps) {
  const config = usePaymentConfig();
  const [pendingKey, setPendingKey] = useState<string | null>(null);
  const [success, setSuccess] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);

  if (
    config.data?.fakeGatewayEnabled !== true ||
    provider !== 'FAKE' ||
    !providerReference
  ) {
    return null;
  }

  const reference = providerReference;

  const run = async (action: ControlAction, key: string, label: string) => {
    setPendingKey(key);
    setSuccess(null);
    setError(null);
    try {
      let message: string;
      if (action.kind === 'refund-outcome') {
        message = (await scriptFakeRefundOutcome(reference, action.outcome))
          .message;
      } else if (action.kind === 'refund-confirm') {
        message = (await confirmFakeRefund(reference)).message;
      } else {
        message = (await scriptFakePaymentStatus(reference, action.outcome))
          .message;
      }
      setSuccess(`${label} for ${reference}: ${message}`);
    } catch (caught) {
      setError(
        messageForProblem(
          problemFromError(caught),
          'The fake gateway control request failed. Please try again.',
        ),
      );
    } finally {
      setPendingKey(null);
    }
  };

  const disabled = pendingKey !== null;

  return (
    <section
      aria-labelledby="fake-gateway-controls-heading"
      className="flex flex-col gap-4 rounded-soft border border-dashed border-line bg-offwhite/60 p-5 shadow-sm"
    >
      <div>
        <h2
          id="fake-gateway-controls-heading"
          className="font-display text-xl font-medium"
        >
          Fake gateway controls
        </h2>
        <p className="mt-1 text-sm text-ink-muted">
          Local fake adapter only. These controls script the fake
          gateway&rsquo;s next response for payment reference{' '}
          <span className="font-medium break-all text-ink">{reference}</span>.
          They do not change the order, payment or refund record directly.
        </p>
      </div>

      {success ? <Alert tone="success">{success}</Alert> : null}
      {error ? <Alert tone="error">{error}</Alert> : null}

      <div
        role="group"
        aria-labelledby="fake-gateway-refund-outcome-heading"
        className="flex flex-col gap-2"
      >
        <h3
          id="fake-gateway-refund-outcome-heading"
          className="text-sm font-medium text-ink"
        >
          Next refund outcome
        </h3>
        <p className="text-xs text-ink-muted">
          Scripts the response for the next refund request on this payment
          reference (one-shot).
        </p>
        <div className="flex flex-wrap gap-2">
          {REFUND_OUTCOMES.map((outcome) => {
            const key = `refund-outcome:${outcome}`;
            return (
              <button
                key={key}
                type="button"
                className={adminButtonSecondary}
                disabled={disabled}
                aria-busy={pendingKey === key || undefined}
                onClick={() =>
                  void run(
                    { kind: 'refund-outcome', outcome },
                    key,
                    `Next refund outcome ${outcome}`,
                  )
                }
              >
                Next refund: {outcome}
              </button>
            );
          })}
        </div>
      </div>

      <div
        role="group"
        aria-labelledby="fake-gateway-refund-confirm-heading"
        className="flex flex-col gap-2"
      >
        <h3
          id="fake-gateway-refund-confirm-heading"
          className="text-sm font-medium text-ink"
        >
          Accepted refund settlement
        </h3>
        <p className="text-xs text-ink-muted">
          Marks an accepted refund as settled (`REFUNDED`) at the fake gateway
          so the refund follow-up job or an admin confirmation can complete it.
        </p>
        <div>
          <button
            type="button"
            className={adminButtonSecondary}
            disabled={disabled}
            aria-busy={pendingKey === 'refund-confirm' || undefined}
            onClick={() =>
              void run(
                { kind: 'refund-confirm' },
                'refund-confirm',
                'Confirm accepted refund',
              )
            }
          >
            Confirm accepted refund
          </button>
        </div>
      </div>

      <div
        role="group"
        aria-labelledby="fake-gateway-payment-status-heading"
        className="flex flex-col gap-2"
      >
        <h3
          id="fake-gateway-payment-status-heading"
          className="text-sm font-medium text-ink"
        >
          Next payment status (pending sweep)
        </h3>
        <p className="text-xs text-ink-muted">
          Scripts what `fetchStatus` reports for this pending payment reference
          the next time the pending-payment sweep runs (one-shot).
        </p>
        <div className="flex flex-wrap gap-2">
          {PAYMENT_STATUSES.map((outcome) => {
            const key = `payment-status:${outcome}`;
            return (
              <button
                key={key}
                type="button"
                className={adminButtonSecondary}
                disabled={disabled}
                aria-busy={pendingKey === key || undefined}
                onClick={() =>
                  void run(
                    { kind: 'payment-status', outcome },
                    key,
                    `Next payment status ${outcome}`,
                  )
                }
              >
                Next payment status: {outcome}
              </button>
            );
          })}
        </div>
      </div>
    </section>
  );
}

export default FakeGatewayControlsPanel;

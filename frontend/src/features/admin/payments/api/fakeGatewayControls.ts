import { httpClient } from '../../../../lib/axios';

/** Admin-only fake-gateway demo controls (fake adapter only; Section 9.10). */

export type FakeRefundOutcome =
  'ACCEPTED' | 'CONFIRMED' | 'REJECTED' | 'TIMEOUT';

export type FakePaymentStatusOutcome =
  'PAID' | 'FAILED' | 'CANCELLED' | 'PENDING';

export interface FakeGatewayControlResponse {
  paymentReference: string;
  outcome: string;
  message: string;
}

export async function scriptFakeRefundOutcome(
  paymentReference: string,
  outcome: FakeRefundOutcome,
): Promise<FakeGatewayControlResponse> {
  const { data } = await httpClient.post<FakeGatewayControlResponse>(
    `/fake-gateway/refunds/${encodeURIComponent(paymentReference)}/outcome`,
    { outcome },
  );
  return data;
}

export async function confirmFakeRefund(
  paymentReference: string,
): Promise<FakeGatewayControlResponse> {
  const { data } = await httpClient.post<FakeGatewayControlResponse>(
    `/fake-gateway/refunds/${encodeURIComponent(paymentReference)}/confirm`,
  );
  return data;
}

export async function scriptFakePaymentStatus(
  paymentReference: string,
  outcome: FakePaymentStatusOutcome,
): Promise<FakeGatewayControlResponse> {
  const { data } = await httpClient.post<FakeGatewayControlResponse>(
    `/fake-gateway/payments/${encodeURIComponent(paymentReference)}/status`,
    { outcome },
  );
  return data;
}

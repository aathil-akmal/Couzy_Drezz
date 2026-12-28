import { httpClient } from '../../../lib/axios';
import type { OrderResponse } from '../../orders/model/types';
import type {
  CheckoutPreviewResponse,
  FakeGatewayOutcome,
  FakeGatewaySimulationResponse,
  PaymentConfigResponse,
  PlaceOrderInput,
} from '../model/types';

/** Feature-owned checkout, order placement and fake-gateway calls (7.6, 7.8, 9.10). */

export async function fetchPaymentConfig(
  signal?: AbortSignal,
): Promise<PaymentConfigResponse> {
  const { data } = await httpClient.get<PaymentConfigResponse>(
    '/payments/config',
    { signal },
  );
  return data;
}

export async function previewCheckout(
  input: { shippingAddressId: number; billingAddressId: number | null },
  signal?: AbortSignal,
): Promise<CheckoutPreviewResponse> {
  const { data } = await httpClient.post<CheckoutPreviewResponse>(
    '/checkout/preview',
    input,
    { signal },
  );
  return data;
}

export async function placeOrder(
  input: PlaceOrderInput,
  idempotencyKey: string,
): Promise<OrderResponse> {
  const { data } = await httpClient.post<OrderResponse>(
    '/account/orders',
    input,
    { headers: { 'Idempotency-Key': idempotencyKey } },
  );
  return data;
}

export async function simulateFakeGateway(
  paymentReference: string,
  outcome: FakeGatewayOutcome,
): Promise<FakeGatewaySimulationResponse> {
  const { data } = await httpClient.post<FakeGatewaySimulationResponse>(
    `/fake-gateway/checkout/${encodeURIComponent(paymentReference)}/simulate`,
    { outcome },
  );
  return data;
}

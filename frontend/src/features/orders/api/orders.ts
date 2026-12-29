import { httpClient } from '../../../lib/axios';
import type { PageResponse } from '../../catalog/model/types';
import type {
  OrderResponse,
  OrderSummary,
  PaymentRetryResponse,
} from '../model/types';

export interface OrderListParams {
  status?: string;
  page: number;
  pageSize: number;
}

/** Feature-owned customer order API calls (Section 7.6). */

export async function fetchOrders(
  params: OrderListParams,
  signal?: AbortSignal,
): Promise<PageResponse<OrderSummary>> {
  const { data } = await httpClient.get<PageResponse<OrderSummary>>(
    '/account/orders',
    {
      signal,
      params: {
        page: params.page,
        pageSize: params.pageSize,
        ...(params.status && params.status !== 'ALL'
          ? { status: params.status }
          : {}),
      },
    },
  );
  return data;
}

export async function fetchOrder(
  orderNumber: string,
  signal?: AbortSignal,
): Promise<OrderResponse> {
  const { data } = await httpClient.get<OrderResponse>(
    `/account/orders/${encodeURIComponent(orderNumber)}`,
    { signal },
  );
  return data;
}

export async function cancelOrder(
  orderNumber: string,
  reason: string,
): Promise<OrderResponse> {
  const trimmed = reason.trim();
  const { data } = await httpClient.post<OrderResponse>(
    `/account/orders/${encodeURIComponent(orderNumber)}/cancel`,
    trimmed === '' ? {} : { reason: trimmed },
  );
  return data;
}

export async function retryOrderPayment(
  orderNumber: string,
  idempotencyKey: string,
): Promise<PaymentRetryResponse> {
  const { data } = await httpClient.post<PaymentRetryResponse>(
    `/account/orders/${encodeURIComponent(orderNumber)}/payments`,
    null,
    { headers: { 'Idempotency-Key': idempotencyKey } },
  );
  return data;
}

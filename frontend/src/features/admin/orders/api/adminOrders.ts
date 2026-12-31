import { httpClient } from '../../../../lib/axios';
import type { PageResponse } from '../../../catalog/model/types';
import type {
  AdminCancelOrderInput,
  AdminOrderDetail,
  AdminOrderListParams,
  AdminOrderSummary,
  DeliverOrderInput,
  ShipOrderInput,
} from '../model/types';

/** Admin order queue, detail and fulfilment calls (Section 7.14). */

export async function fetchAdminOrders(
  params: AdminOrderListParams,
  signal?: AbortSignal,
): Promise<PageResponse<AdminOrderSummary>> {
  const query: Record<string, string | number> = {
    page: params.page,
    pageSize: params.pageSize,
  };
  if (params.status) {
    query['status'] = params.status;
  }
  if (params.paymentMethod) {
    query['paymentMethod'] = params.paymentMethod;
  }
  if (params.from) {
    query['from'] = params.from;
  }
  if (params.to) {
    query['to'] = params.to;
  }
  if (params.q) {
    query['q'] = params.q;
  }
  if (params.sort) {
    query['sort'] = params.sort;
  }
  const { data } = await httpClient.get<PageResponse<AdminOrderSummary>>(
    '/admin/orders',
    { signal, params: query },
  );
  return data;
}

export async function fetchAdminOrder(
  orderNumber: string,
  signal?: AbortSignal,
): Promise<AdminOrderDetail> {
  const { data } = await httpClient.get<AdminOrderDetail>(
    `/admin/orders/${encodeURIComponent(orderNumber)}`,
    { signal },
  );
  return data;
}

export async function shipAdminOrder(
  orderNumber: string,
  input: ShipOrderInput,
): Promise<AdminOrderDetail> {
  const body: Record<string, string> = {
    carrier: input.carrier.trim(),
    trackingNumber: input.trackingNumber.trim(),
  };
  if (input.trackingUrl && input.trackingUrl.trim() !== '') {
    body['trackingUrl'] = input.trackingUrl.trim();
  }
  const { data } = await httpClient.post<AdminOrderDetail>(
    `/admin/orders/${encodeURIComponent(orderNumber)}/ship`,
    body,
  );
  return data;
}

export async function deliverAdminOrder(
  orderNumber: string,
  input: DeliverOrderInput = {},
): Promise<AdminOrderDetail> {
  const body =
    input.codCollected === undefined
      ? {}
      : { codCollected: input.codCollected };
  const { data } = await httpClient.post<AdminOrderDetail>(
    `/admin/orders/${encodeURIComponent(orderNumber)}/deliver`,
    body,
  );
  return data;
}

export async function cancelAdminOrder(
  orderNumber: string,
  input: AdminCancelOrderInput,
): Promise<AdminOrderDetail> {
  const body: Record<string, unknown> = { reason: input.reason.trim() };
  if (input.refusedCod === true) {
    body['refusedCod'] = true;
  }
  const { data } = await httpClient.post<AdminOrderDetail>(
    `/admin/orders/${encodeURIComponent(orderNumber)}/cancel`,
    body,
  );
  return data;
}

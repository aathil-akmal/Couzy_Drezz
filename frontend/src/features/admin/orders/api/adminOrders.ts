import { httpClient } from '../../../../lib/axios';
import type { PageResponse } from '../../../catalog/model/types';
import type {
  AdminOrderDetail,
  AdminOrderListParams,
  AdminOrderSummary,
} from '../model/types';

/** Read-only admin order queue and detail calls (Section 7.14). */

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

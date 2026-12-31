import { httpClient } from '../../../../lib/axios';
import type { PageResponse } from '../../../catalog/model/types';
import type {
  AdminPaymentDetail,
  AdminPaymentListParams,
  AdminPaymentSummary,
  AdminRefundDetail,
  AdminRefundListParams,
  RefundSummary,
} from '../model/types';

/** Admin payment and refund calls (Sections 7.15 and 9.6). */

function pageQuery(params: {
  page: number;
  pageSize: number;
  [key: string]: string | number | boolean | undefined;
}): Record<string, string | number> {
  const query: Record<string, string | number> = {
    page: params.page,
    pageSize: params.pageSize,
  };
  for (const [key, value] of Object.entries(params)) {
    if (key === 'page' || key === 'pageSize' || value === undefined) {
      continue;
    }
    if (typeof value === 'boolean') {
      if (value) {
        query[key] = 'true';
      }
      continue;
    }
    if (typeof value === 'string' && value.trim() === '') {
      continue;
    }
    query[key] = value;
  }
  return query;
}

export async function fetchAdminPayments(
  params: AdminPaymentListParams,
  signal?: AbortSignal,
): Promise<PageResponse<AdminPaymentSummary>> {
  const { data } = await httpClient.get<PageResponse<AdminPaymentSummary>>(
    '/admin/payments',
    { signal, params: pageQuery({ ...params }) },
  );
  return data;
}

export async function fetchAdminPayment(
  paymentId: number | string,
  signal?: AbortSignal,
): Promise<AdminPaymentDetail> {
  const { data } = await httpClient.get<AdminPaymentDetail>(
    `/admin/payments/${encodeURIComponent(String(paymentId))}`,
    { signal },
  );
  return data;
}

export async function requestPaymentRefund(
  paymentId: number | string,
  input: {
    reason: string;
    note?: string;
    idempotencyKey: string;
  },
): Promise<RefundSummary> {
  const body: Record<string, string> = { reason: input.reason.trim() };
  if (input.note && input.note.trim() !== '') {
    body['note'] = input.note.trim();
  }
  const { data } = await httpClient.post<RefundSummary>(
    `/admin/payments/${encodeURIComponent(String(paymentId))}/refunds`,
    body,
    { headers: { 'Idempotency-Key': input.idempotencyKey } },
  );
  return data;
}

export async function fetchAdminRefunds(
  params: AdminRefundListParams,
  signal?: AbortSignal,
): Promise<PageResponse<RefundSummary>> {
  const { data } = await httpClient.get<PageResponse<RefundSummary>>(
    '/admin/refunds',
    { signal, params: pageQuery({ ...params }) },
  );
  return data;
}

export async function fetchAdminRefund(
  refundId: number | string,
  signal?: AbortSignal,
): Promise<AdminRefundDetail> {
  const { data } = await httpClient.get<AdminRefundDetail>(
    `/admin/refunds/${encodeURIComponent(String(refundId))}`,
    { signal },
  );
  return data;
}

export async function confirmAdminRefund(
  refundId: number | string,
  note?: string,
): Promise<RefundSummary> {
  const trimmed = note?.trim() ?? '';
  const { data } = await httpClient.post<RefundSummary>(
    `/admin/refunds/${encodeURIComponent(String(refundId))}/confirm`,
    trimmed === '' ? {} : { note: trimmed },
  );
  return data;
}

export async function cancelAdminRefund(
  refundId: number | string,
  note?: string,
): Promise<RefundSummary> {
  const trimmed = note?.trim() ?? '';
  const { data } = await httpClient.post<RefundSummary>(
    `/admin/refunds/${encodeURIComponent(String(refundId))}/cancel`,
    trimmed === '' ? {} : { note: trimmed },
  );
  return data;
}

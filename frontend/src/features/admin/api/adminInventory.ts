import { httpClient } from '../../../lib/axios';
import type { PageResponse } from '../../catalog/model/types';
import type {
  AdminInventoryListParams,
  InventoryAdjustmentInput,
  InventoryMovementResponse,
  InventoryViewResponse,
} from '../model/types';

/** Feature-owned admin inventory API calls (Section 7.12). */

export async function fetchAdminInventory(
  params: AdminInventoryListParams,
  signal?: AbortSignal,
): Promise<PageResponse<InventoryViewResponse>> {
  const query: Record<string, string | number | boolean> = {};
  if (params.q?.trim()) query['q'] = params.q.trim();
  if (params.lowStock) query['lowStock'] = true;
  if (params.page !== undefined) query['page'] = params.page;
  if (params.pageSize !== undefined) query['pageSize'] = params.pageSize;
  const { data } = await httpClient.get<PageResponse<InventoryViewResponse>>(
    '/admin/inventory',
    { params: query, signal },
  );
  return data;
}

export async function adjustAdminInventory(
  input: InventoryAdjustmentInput,
): Promise<InventoryViewResponse> {
  const { data } = await httpClient.post<InventoryViewResponse>(
    '/admin/inventory/adjustments',
    input,
  );
  return data;
}

export async function fetchInventoryMovements(
  variantId: number,
  params: { page?: number; pageSize?: number },
  signal?: AbortSignal,
): Promise<PageResponse<InventoryMovementResponse>> {
  const query: Record<string, number> = {};
  if (params.page !== undefined) query['page'] = params.page;
  if (params.pageSize !== undefined) query['pageSize'] = params.pageSize;
  const { data } = await httpClient.get<
    PageResponse<InventoryMovementResponse>
  >(`/admin/inventory/${variantId}/movements`, { params: query, signal });
  return data;
}

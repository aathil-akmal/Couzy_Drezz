import { useQuery } from '@tanstack/react-query';
import { queryKeys } from '../../../lib/queryKeys';
import {
  fetchAdminInventory,
  fetchInventoryMovements,
} from '../api/adminInventory';
import type { AdminInventoryListParams } from '../model/types';

export function useAdminInventory(params: AdminInventoryListParams) {
  return useQuery({
    queryKey: queryKeys.adminInventory(params),
    queryFn: ({ signal }) => fetchAdminInventory(params, signal),
    retry: false,
  });
}

export function useInventoryMovements(variantId: number | null, page: number) {
  return useQuery({
    queryKey: queryKeys.adminMovements(variantId ?? 0, page),
    queryFn: ({ signal }) =>
      fetchInventoryMovements(variantId ?? 0, { page, pageSize: 10 }, signal),
    enabled: variantId !== null,
    retry: false,
  });
}

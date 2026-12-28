import { useQuery } from '@tanstack/react-query';
import { queryKeys } from '../../../../lib/queryKeys';
import { fetchAdminOrder, fetchAdminOrders } from '../api/adminOrders';
import type { AdminOrderListParams } from '../model/types';

export function useAdminOrders(params: AdminOrderListParams) {
  return useQuery({
    queryKey: queryKeys.adminOrders(params),
    queryFn: ({ signal }) => fetchAdminOrders(params, signal),
    retry: false,
  });
}

export function useAdminOrder(orderNumber: string | undefined) {
  return useQuery({
    queryKey: queryKeys.adminOrder(orderNumber ?? ''),
    queryFn: ({ signal }) => fetchAdminOrder(orderNumber ?? '', signal),
    enabled: Boolean(orderNumber),
    retry: false,
  });
}

import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { queryKeys } from '../../../../lib/queryKeys';
import {
  cancelAdminOrder,
  deliverAdminOrder,
  fetchAdminOrder,
  fetchAdminOrders,
  shipAdminOrder,
} from '../api/adminOrders';
import type {
  AdminCancelOrderInput,
  AdminOrderDetail,
  AdminOrderListParams,
  DeliverOrderInput,
  ShipOrderInput,
} from '../model/types';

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

function useAdminOrderMutation<TInput>(
  orderNumber: string | undefined,
  mutationFn: (orderNumber: string, input: TInput) => Promise<AdminOrderDetail>,
) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (input: TInput) => mutationFn(orderNumber ?? '', input),
    onSuccess: (detail) => {
      queryClient.setQueryData(
        queryKeys.adminOrder(detail.orderNumber),
        detail,
      );
      void queryClient.invalidateQueries({ queryKey: ['admin', 'orders'] });
      void queryClient.invalidateQueries({ queryKey: ['admin', 'payments'] });
      void queryClient.invalidateQueries({ queryKey: ['admin', 'payment'] });
      void queryClient.invalidateQueries({ queryKey: ['admin', 'refunds'] });
      void queryClient.invalidateQueries({ queryKey: ['admin', 'refund'] });
    },
  });
}

export function useShipAdminOrder(orderNumber: string | undefined) {
  return useAdminOrderMutation<ShipOrderInput>(orderNumber, shipAdminOrder);
}

export function useDeliverAdminOrder(orderNumber: string | undefined) {
  return useAdminOrderMutation<DeliverOrderInput>(
    orderNumber,
    (number, input) => deliverAdminOrder(number, input),
  );
}

export function useCancelAdminOrder(orderNumber: string | undefined) {
  return useAdminOrderMutation<AdminCancelOrderInput>(
    orderNumber,
    cancelAdminOrder,
  );
}

import {
  useMutation,
  useQuery,
  useQueryClient,
  type UseQueryOptions,
} from '@tanstack/react-query';
import { queryKeys } from '../../../lib/queryKeys';
import {
  cancelOrder,
  fetchOrder,
  fetchOrders,
  retryOrderPayment,
  type OrderListParams,
} from '../api/orders';
import type { OrderResponse } from '../model/types';

export function useOrdersQuery(params: OrderListParams) {
  return useQuery({
    queryKey: queryKeys.orders(params),
    queryFn: ({ signal }) => fetchOrders(params, signal),
    retry: false,
  });
}

export function useOrderQuery(
  orderNumber: string | undefined,
  options: {
    refetchInterval?: UseQueryOptions<OrderResponse, Error>['refetchInterval'];
  } = {},
) {
  return useQuery({
    queryKey: queryKeys.order(orderNumber ?? ''),
    queryFn: ({ signal }) => fetchOrder(orderNumber ?? '', signal),
    enabled: Boolean(orderNumber),
    retry: false,
    refetchInterval: options.refetchInterval,
  });
}

export function useCancelOrder() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({
      orderNumber,
      reason,
    }: {
      orderNumber: string;
      reason: string;
    }) => cancelOrder(orderNumber, reason),
    onSuccess: (order) => {
      queryClient.setQueryData(queryKeys.order(order.orderNumber), order);
      void queryClient.invalidateQueries({ queryKey: ['account', 'orders'] });
      void queryClient.invalidateQueries({ queryKey: queryKeys.cart });
    },
  });
}

export function useRetryPayment() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({
      orderNumber,
      idempotencyKey,
    }: {
      orderNumber: string;
      idempotencyKey: string;
    }) => retryOrderPayment(orderNumber, idempotencyKey),
    onSuccess: (_result, variables) => {
      void queryClient.invalidateQueries({
        queryKey: queryKeys.order(variables.orderNumber),
      });
      void queryClient.invalidateQueries({ queryKey: ['account', 'orders'] });
    },
  });
}

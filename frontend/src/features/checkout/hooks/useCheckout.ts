import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { queryKeys } from '../../../lib/queryKeys';
import {
  fetchPaymentConfig,
  placeOrder,
  previewCheckout,
  simulateFakeGateway,
} from '../api/checkout';
import type { FakeGatewayOutcome, PlaceOrderInput } from '../model/types';

export function usePaymentConfig() {
  return useQuery({
    queryKey: queryKeys.paymentConfig,
    queryFn: ({ signal }) => fetchPaymentConfig(signal),
    retry: false,
    staleTime: 5 * 60_000,
  });
}

export function useCheckoutPreview(
  shippingAddressId: number | null,
  billingAddressId: number | null,
) {
  return useQuery({
    queryKey: queryKeys.checkoutPreview(
      shippingAddressId ?? 0,
      billingAddressId,
    ),
    queryFn: ({ signal }) =>
      previewCheckout(
        {
          shippingAddressId: shippingAddressId ?? 0,
          billingAddressId,
        },
        signal,
      ),
    enabled: shippingAddressId !== null && shippingAddressId > 0,
    retry: false,
  });
}

export function usePlaceOrder() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({
      input,
      idempotencyKey,
    }: {
      input: PlaceOrderInput;
      idempotencyKey: string;
    }) => placeOrder(input, idempotencyKey),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: queryKeys.cart });
      void queryClient.invalidateQueries({
        queryKey: queryKeys.checkoutPreviewAll,
      });
      void queryClient.invalidateQueries({ queryKey: ['account', 'orders'] });
    },
  });
}

export function useSimulateFakeGateway() {
  return useMutation({
    mutationFn: ({
      paymentReference,
      outcome,
    }: {
      paymentReference: string;
      outcome: FakeGatewayOutcome;
    }) => simulateFakeGateway(paymentReference, outcome),
  });
}

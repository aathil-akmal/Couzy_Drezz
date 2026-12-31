import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { queryKeys } from '../../../../lib/queryKeys';
import {
  cancelAdminRefund,
  confirmAdminRefund,
  fetchAdminPayment,
  fetchAdminPayments,
  fetchAdminRefund,
  fetchAdminRefunds,
  requestPaymentRefund,
} from '../api/adminPayments';
import type {
  AdminPaymentListParams,
  AdminRefundListParams,
  RefundSummary,
} from '../model/types';

export function useAdminPayments(params: AdminPaymentListParams) {
  return useQuery({
    queryKey: queryKeys.adminPayments(params),
    queryFn: ({ signal }) => fetchAdminPayments(params, signal),
    retry: false,
  });
}

export function useAdminPayment(paymentId: number | undefined) {
  return useQuery({
    queryKey: queryKeys.adminPayment(paymentId ?? ''),
    queryFn: ({ signal }) => fetchAdminPayment(paymentId ?? '', signal),
    enabled: paymentId !== undefined && Number.isFinite(paymentId),
    retry: false,
  });
}

export function useAdminRefunds(params: AdminRefundListParams) {
  return useQuery({
    queryKey: queryKeys.adminRefunds(params),
    queryFn: ({ signal }) => fetchAdminRefunds(params, signal),
    retry: false,
  });
}

export function useAdminRefund(refundId: number | undefined) {
  return useQuery({
    queryKey: queryKeys.adminRefund(refundId ?? ''),
    queryFn: ({ signal }) => fetchAdminRefund(refundId ?? '', signal),
    enabled: refundId !== undefined && Number.isFinite(refundId),
    retry: false,
  });
}

function invalidatePaymentAndRefundQueries(
  queryClient: ReturnType<typeof useQueryClient>,
) {
  void queryClient.invalidateQueries({ queryKey: ['admin', 'payments'] });
  void queryClient.invalidateQueries({ queryKey: ['admin', 'payment'] });
  void queryClient.invalidateQueries({ queryKey: ['admin', 'refunds'] });
  void queryClient.invalidateQueries({ queryKey: ['admin', 'refund'] });
  void queryClient.invalidateQueries({ queryKey: ['admin', 'orders'] });
  void queryClient.invalidateQueries({ queryKey: ['admin', 'order'] });
}

export function useRequestRefund(paymentId: number | undefined) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (input: {
      reason: string;
      note?: string;
      idempotencyKey: string;
    }) => requestPaymentRefund(paymentId ?? '', input),
    onSuccess: (refund: RefundSummary) => {
      invalidatePaymentAndRefundQueries(queryClient);
      if (paymentId !== undefined) {
        void queryClient.invalidateQueries({
          queryKey: queryKeys.adminPayment(paymentId),
        });
      }
      void refund;
    },
  });
}

export function useConfirmRefund(refundId: number | undefined) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (note?: string) => confirmAdminRefund(refundId ?? '', note),
    onSuccess: () => {
      invalidatePaymentAndRefundQueries(queryClient);
      if (refundId !== undefined) {
        void queryClient.invalidateQueries({
          queryKey: queryKeys.adminRefund(refundId),
        });
      }
    },
  });
}

export function useCancelRefund(refundId: number | undefined) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (note?: string) => cancelAdminRefund(refundId ?? '', note),
    onSuccess: () => {
      invalidatePaymentAndRefundQueries(queryClient);
      if (refundId !== undefined) {
        void queryClient.invalidateQueries({
          queryKey: queryKeys.adminRefund(refundId),
        });
      }
    },
  });
}

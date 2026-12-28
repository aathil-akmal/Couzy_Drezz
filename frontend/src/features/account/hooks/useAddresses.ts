import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { queryKeys } from '../../../lib/queryKeys';
import {
  createAddress,
  deleteAddress,
  fetchAddresses,
  setDefaultAddress,
  updateAddress,
} from '../api/addresses';
import type { Address, AddressInput, DefaultAddressType } from '../model/types';

function useRefreshAddresses() {
  const queryClient = useQueryClient();
  return (updated: Address) => {
    void queryClient.invalidateQueries({ queryKey: queryKeys.addresses });
    queryClient.setQueryData<Address[]>(queryKeys.addresses, (current) =>
      current?.map((address) => {
        if (address.id === updated.id) {
          return updated;
        }
        if (updated.isDefaultShipping && address.isDefaultShipping) {
          return { ...address, isDefaultShipping: false };
        }
        if (updated.isDefaultBilling && address.isDefaultBilling) {
          return { ...address, isDefaultBilling: false };
        }
        return address;
      }),
    );
    void queryClient.invalidateQueries({
      queryKey: queryKeys.checkoutPreviewAll,
    });
  };
}

export function useAddresses(enabled = true) {
  return useQuery({
    queryKey: queryKeys.addresses,
    queryFn: ({ signal }) => fetchAddresses(signal),
    enabled,
    retry: false,
  });
}

export function useCreateAddress() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (input: AddressInput) => createAddress(input),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: queryKeys.addresses });
    },
  });
}

export function useUpdateAddress() {
  const refresh = useRefreshAddresses();
  return useMutation({
    mutationFn: ({ id, input }: { id: number; input: AddressInput }) =>
      updateAddress(id, input),
    onSuccess: refresh,
  });
}

export function useDeleteAddress() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (id: number) => deleteAddress(id),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: queryKeys.addresses });
      void queryClient.invalidateQueries({
        queryKey: queryKeys.checkoutPreviewAll,
      });
    },
  });
}

export function useSetDefaultAddress() {
  const refresh = useRefreshAddresses();
  return useMutation({
    mutationFn: ({ id, type }: { id: number; type: DefaultAddressType }) =>
      setDefaultAddress(id, type),
    onSuccess: refresh,
  });
}

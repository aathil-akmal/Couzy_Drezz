import { useEffect } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { queryKeys } from '../../../lib/queryKeys';
import {
  addCartItem,
  clearCart,
  fetchCart,
  removeCartItem,
  updateCartItem,
} from '../api/cart';
import { setCartBadgeCount } from '../cartBadge';
import type { CartAvailability, CartResponse } from '../model/types';

export function useCartQuery(enabled = true) {
  const query = useQuery({
    queryKey: queryKeys.cart,
    queryFn: ({ signal }) => fetchCart(signal),
    enabled,
    staleTime: 0,
  });

  useEffect(() => {
    if (query.data) {
      setCartBadgeCount(query.data.totalQuantity);
    }
  }, [query.data]);

  return query;
}

function useApplyCart() {
  const queryClient = useQueryClient();
  return (cart: CartResponse) => {
    queryClient.setQueryData(queryKeys.cart, cart);
    setCartBadgeCount(cart.totalQuantity);
    void queryClient.invalidateQueries({
      queryKey: queryKeys.checkoutPreviewAll,
    });
  };
}

export function useAddCartItem() {
  const applyCart = useApplyCart();
  return useMutation({
    mutationFn: ({
      variantId,
      quantity,
    }: {
      variantId: number;
      quantity: number;
    }) => addCartItem(variantId, quantity),
    onSuccess: applyCart,
  });
}

export function useUpdateCartItem() {
  const applyCart = useApplyCart();
  return useMutation({
    mutationFn: ({
      variantId,
      quantity,
    }: {
      variantId: number;
      quantity: number;
    }) => updateCartItem(variantId, quantity),
    onSuccess: applyCart,
  });
}

export function useRemoveCartItem() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (variantId: number) => removeCartItem(variantId),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: queryKeys.cart });
      void queryClient.invalidateQueries({
        queryKey: queryKeys.checkoutPreviewAll,
      });
    },
  });
}

export function useClearCart() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: clearCart,
    onSuccess: () => {
      queryClient.setQueryData<CartResponse>(queryKeys.cart, {
        items: [],
        subtotal: '0.00',
        currency: 'LKR',
        totalQuantity: 0,
      });
      setCartBadgeCount(0);
      void queryClient.invalidateQueries({
        queryKey: queryKeys.checkoutPreviewAll,
      });
    },
  });
}

export function isBlockingAvailability(
  availability: CartAvailability,
): boolean {
  return (
    availability === 'UNAVAILABLE' || availability === 'INSUFFICIENT_STOCK'
  );
}

export function cartHasBlockingLines(cart: CartResponse | undefined): boolean {
  return (
    cart?.items.some((item) => isBlockingAvailability(item.availability)) ??
    false
  );
}

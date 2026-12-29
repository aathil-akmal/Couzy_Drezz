import { httpClient } from '../../../lib/axios';
import type { CartResponse } from '../model/types';

/** Feature-owned cart calls (Section 7.5). The server recalculates prices. */

export async function fetchCart(signal?: AbortSignal): Promise<CartResponse> {
  const { data } = await httpClient.get<CartResponse>('/cart', { signal });
  return data;
}

export async function addCartItem(
  variantId: number,
  quantity: number,
): Promise<CartResponse> {
  const { data } = await httpClient.post<CartResponse>('/cart/items', {
    variantId,
    quantity,
  });
  return data;
}

export async function updateCartItem(
  variantId: number,
  quantity: number,
): Promise<CartResponse> {
  const { data } = await httpClient.patch<CartResponse>(
    `/cart/items/${variantId}`,
    { quantity },
  );
  return data;
}

export async function removeCartItem(variantId: number): Promise<void> {
  await httpClient.delete(`/cart/items/${variantId}`);
}

export async function clearCart(): Promise<void> {
  await httpClient.delete('/cart');
}

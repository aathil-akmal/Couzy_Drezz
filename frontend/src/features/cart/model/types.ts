export type CartAvailability =
  'OK' | 'LOW_STOCK' | 'INSUFFICIENT_STOCK' | 'UNAVAILABLE';

export interface CartItem {
  variantId: number;
  productId: number;
  productName: string;
  productSlug: string;
  variantSku: string;
  colorName: string;
  sizeLabel: string;
  imageUrl: string | null;
  unitPrice: string;
  quantity: number;
  lineTotal: string;
  availability: CartAvailability;
  availableQuantity: number;
}

export interface CartResponse {
  items: CartItem[];
  subtotal: string;
  currency: string;
  totalQuantity: number;
}

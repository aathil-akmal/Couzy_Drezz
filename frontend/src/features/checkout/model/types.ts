import type { PaymentMethod } from '../../orders/model/types';

export type Availability =
  'OK' | 'LOW_STOCK' | 'INSUFFICIENT_STOCK' | 'UNAVAILABLE';

export interface PreviewItem {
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
  availability: Availability;
  availableQuantity: number;
}

export interface CheckoutPreviewResponse {
  items: PreviewItem[];
  subtotal: string;
  shippingFee: string;
  taxTotal: string;
  discountTotal: string;
  grandTotal: string;
  currency: string;
  warnings: string[];
}

export interface PlaceOrderInput {
  shippingAddressId: number;
  billingAddressId: number | null;
  paymentMethod: PaymentMethod;
}

export interface PaymentConfigResponse {
  fakeGatewayEnabled: boolean;
}

export type FakeGatewayOutcome = 'SUCCESS' | 'FAILED' | 'CANCELLED';

export interface FakeGatewaySimulationResponse {
  orderNumber: string;
  outcome: FakeGatewayOutcome;
  orderStatus: string;
}

/** Random key for one checkout/retry attempt (never derived from secrets). */
export function newIdempotencyKey(prefix: string): string {
  if (
    typeof crypto !== 'undefined' &&
    typeof crypto.randomUUID === 'function'
  ) {
    return `${prefix}-${crypto.randomUUID()}`;
  }
  return `${prefix}-${Date.now()}-${Math.random().toString(36).slice(2, 12)}`;
}

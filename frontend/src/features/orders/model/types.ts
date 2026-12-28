export type OrderStatus =
  'AWAITING_PAYMENT' | 'PROCESSING' | 'SHIPPED' | 'DELIVERED' | 'CANCELLED';

export type PaymentMethod = 'COD' | 'ONLINE';

export type PaymentStatus =
  | 'PENDING'
  | 'PAID'
  | 'FAILED'
  | 'CANCELLED'
  | 'REFUND_PENDING'
  | 'REFUNDED'
  | 'CHARGEBACK';

export interface PaymentSummary {
  id: number;
  provider: string;
  providerReference: string;
  status: PaymentStatus;
  amount: string;
  currency: string;
  methodDetail: string | null;
  redirectUrl: string | null;
  failureCode: string | null;
  failureMessage: string | null;
  paidAt: string | null;
  refundedAt: string | null;
  createdAt: string;
  updatedAt: string;
}

export interface OrderAddress {
  recipientName: string;
  phone: string;
  line1: string;
  line2: string | null;
  province: string;
  district: string;
  city: string;
  postalCode: string;
  countryCode: string;
}

export interface OrderItem {
  id: number;
  variantId: number;
  productName: string;
  productSlug: string;
  variantSku: string;
  colorName: string;
  sizeLabel: string;
  imageUrl: string | null;
  unitPrice: string;
  quantity: number;
  lineTotal: string;
  reviewEligible: boolean;
}

export interface OrderStatusHistory {
  fromStatus: string | null;
  toStatus: string;
  changedByUserId: number | null;
  note: string | null;
  createdAt: string;
}

export interface OrderResponse {
  orderNumber: string;
  status: OrderStatus;
  paymentMethod: PaymentMethod;
  currency: string;
  subtotal: string;
  shippingFee: string;
  taxTotal: string;
  discountTotal: string;
  grandTotal: string;
  placedAt: string;
  confirmedAt: string | null;
  shippedAt: string | null;
  deliveredAt: string | null;
  cancelledAt: string | null;
  cancellationReason: string | null;
  stockReservedUntil: string | null;
  carrier: string | null;
  trackingNumber: string | null;
  trackingUrl: string | null;
  shippingAddress: OrderAddress | null;
  billingAddress: OrderAddress | null;
  items: OrderItem[];
  statusHistory: OrderStatusHistory[];
  payment: PaymentSummary | null;
}

export interface OrderSummary {
  orderNumber: string;
  status: OrderStatus;
  paymentMethod: PaymentMethod;
  currency: string;
  grandTotal: string;
  totalQuantity: number;
  placedAt: string;
  stockReservedUntil: string | null;
  paymentStatus: PaymentStatus | null;
}

export interface PaymentRetryResponse {
  orderNumber: string;
  stockReservedUntil: string;
  payment: PaymentSummary;
}

export const ORDER_STATUS_LABELS: Record<OrderStatus, string> = {
  AWAITING_PAYMENT: 'Awaiting payment',
  PROCESSING: 'Processing',
  SHIPPED: 'Shipped',
  DELIVERED: 'Delivered',
  CANCELLED: 'Cancelled',
};

export const PAYMENT_STATUS_LABELS: Record<PaymentStatus, string> = {
  PENDING: 'Pending',
  PAID: 'Paid',
  FAILED: 'Failed',
  CANCELLED: 'Cancelled',
  REFUND_PENDING: 'Refund pending',
  REFUNDED: 'Refunded',
  CHARGEBACK: 'Chargeback',
};

export const PAYMENT_METHOD_LABELS: Record<PaymentMethod, string> = {
  COD: 'Cash on delivery',
  ONLINE: 'Online card payment',
};

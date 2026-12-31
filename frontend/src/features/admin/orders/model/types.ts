import type {
  PaymentMethod,
  PaymentSummary,
  OrderAddress,
  OrderItem,
  OrderStatus,
  OrderStatusHistory,
} from '../../../orders/model/types';
import type { RefundSummary } from '../../payments/model/types';

export interface AdminOrderListParams {
  status?: string;
  paymentMethod?: string;
  from?: string;
  to?: string;
  q?: string;
  sort?: string;
  page: number;
  pageSize: number;
}

export interface AdminOrderSummary {
  orderNumber: string;
  status: OrderStatus;
  paymentMethod: PaymentMethod;
  currency: string;
  grandTotal: string;
  totalQuantity: number;
  placedAt: string;
  stockReservedUntil: string | null;
  userId: number;
  customerEmail: string | null;
  customerName: string | null;
}

export interface AdminCustomerSummary {
  userId: number;
  email: string | null;
  firstName: string | null;
  lastName: string | null;
  phone: string | null;
}

export interface AdminStockMovement {
  id: number;
  variantId: number;
  type: string;
  onHandDelta: number;
  reservedDelta: number;
  reason: string | null;
  actorUserId: number | null;
  createdAt: string;
}

export interface AdminOrderDetail {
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
  customer: AdminCustomerSummary;
  shippingAddress: OrderAddress | null;
  billingAddress: OrderAddress | null;
  items: OrderItem[];
  payments: PaymentSummary[];
  refunds: RefundSummary[];
  statusHistory: OrderStatusHistory[];
  stockMovements: AdminStockMovement[];
}

export interface ShipOrderInput {
  carrier: string;
  trackingNumber: string;
  trackingUrl?: string;
}

export interface DeliverOrderInput {
  codCollected?: boolean;
}

export interface AdminCancelOrderInput {
  reason: string;
  refusedCod?: boolean;
}

import type {
  PaymentMethod,
  PaymentStatus,
  PaymentSummary,
} from '../../../orders/model/types';

export type RefundStatus =
  | 'REQUESTED'
  | 'PROCESSING'
  | 'MANUAL_PENDING'
  | 'COMPLETED'
  | 'FAILED'
  | 'CANCELLED';

export type RefundMode = 'API' | 'MANUAL';

export type RefundOrigin = 'ADMIN' | 'CUSTOMER' | 'SYSTEM';

export interface RefundSummary {
  id: number;
  paymentId: number;
  orderId: number;
  amount: string;
  currency: string;
  mode: RefundMode | string;
  status: RefundStatus | string;
  reason: string;
  note: string | null;
  origin: RefundOrigin | string;
  providerReference: string | null;
  providerStatus: string | null;
  requestedByUserId: number | null;
  confirmedByUserId: number | null;
  confirmedAt: string | null;
  createdAt: string;
  updatedAt: string;
  paymentProvider: string | null;
  paymentProviderReference: string | null;
  escalated: boolean;
  flagged: boolean;
}

export interface AdminPaymentListParams {
  status?: string;
  provider?: string;
  from?: string;
  to?: string;
  q?: string;
  stuck?: boolean;
  refundPending?: boolean;
  page: number;
  pageSize: number;
}

export interface AdminPaymentSummary {
  id: number;
  orderId: number;
  orderNumber: string | null;
  customerEmail: string | null;
  provider: string;
  providerReference: string | null;
  status: PaymentStatus | string;
  amount: string;
  currency: string;
  methodDetail: string | null;
  failureCode: string | null;
  failureMessage: string | null;
  paidAt: string | null;
  refundedAt: string | null;
  createdAt: string;
  updatedAt: string;
  stuck: boolean;
  refundPending: boolean;
  chargeback: boolean;
}

export interface PaymentEvent {
  id: number;
  provider: string;
  providerEventId: string | null;
  eventType: string;
  signatureVerified: boolean;
  processingResult: string;
  payload: string | null;
  receivedAt: string;
  processedAt: string | null;
}

export interface AdminOrderSnapshot {
  orderId: number;
  orderNumber: string;
  userId: number;
  status: string;
  paymentMethod: PaymentMethod | string;
  currency: string;
  grandTotal: string;
  placedAt: string;
  confirmedAt: string | null;
  shippedAt: string | null;
  deliveredAt: string | null;
  cancelledAt: string | null;
  cancellationReason: string | null;
  customerEmail: string | null;
  customerName: string | null;
}

export interface AdminPaymentDetail {
  id: number;
  orderId: number;
  provider: string;
  providerReference: string | null;
  status: PaymentStatus | string;
  amount: string;
  currency: string;
  methodDetail: string | null;
  redirectUrl: string | null;
  failureCode: string | null;
  failureMessage: string | null;
  providerRefundReference: string | null;
  paidAt: string | null;
  refundedAt: string | null;
  createdAt: string;
  updatedAt: string;
  stuck: boolean;
  refundPending: boolean;
  chargeback: boolean;
  order: AdminOrderSnapshot | null;
  attempts: PaymentSummary[];
  events: PaymentEvent[];
  refunds: RefundSummary[];
}

export interface AdminRefundListParams {
  status?: string;
  mode?: string;
  from?: string;
  to?: string;
  page: number;
  pageSize: number;
}

export interface AdminRefundAudit {
  id: number;
  action: string;
  actorUserId: number | null;
  actorEmail: string | null;
  detail: string | null;
  createdAt: string;
}

export interface AdminRefundDetail {
  refund: RefundSummary;
  payment: PaymentSummary;
  order: AdminOrderSnapshot | null;
  history: AdminRefundAudit[];
}

export const PAYMENT_STATUS_OPTIONS: PaymentStatus[] = [
  'PENDING',
  'PAID',
  'FAILED',
  'CANCELLED',
  'REFUND_PENDING',
  'REFUNDED',
  'CHARGEBACK',
];

export const REFUND_STATUS_OPTIONS: RefundStatus[] = [
  'REQUESTED',
  'PROCESSING',
  'MANUAL_PENDING',
  'COMPLETED',
  'FAILED',
  'CANCELLED',
];

export const REFUND_STATUS_LABELS: Record<RefundStatus, string> = {
  REQUESTED: 'Requested',
  PROCESSING: 'Processing',
  MANUAL_PENDING: 'Manual pending',
  COMPLETED: 'Completed',
  FAILED: 'Failed',
  CANCELLED: 'Cancelled',
};

export const REFUND_MODE_LABELS: Record<RefundMode, string> = {
  API: 'Gateway API',
  MANUAL: 'Manual',
};

export const REFUND_ORIGIN_LABELS: Record<RefundOrigin, string> = {
  ADMIN: 'Admin',
  CUSTOMER: 'Customer',
  SYSTEM: 'System',
};

export function refundStatusLabel(value: string): string {
  return REFUND_STATUS_LABELS[value as RefundStatus] ?? value;
}

export function refundModeLabel(value: string): string {
  return REFUND_MODE_LABELS[value as RefundMode] ?? value;
}

export function refundOriginLabel(value: string): string {
  return REFUND_ORIGIN_LABELS[value as RefundOrigin] ?? value;
}

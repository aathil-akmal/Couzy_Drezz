import type {
  AdminOrderSnapshot,
  AdminPaymentDetail,
  AdminPaymentSummary,
  AdminRefundDetail,
  RefundSummary,
} from '../../features/admin/payments/model/types';
import { ONLINE_PAYMENT_PAID, ORDER_ADDRESS_HOME } from './orders';

export const TEST_REFUND_SUMMARY: RefundSummary = {
  id: 801,
  paymentId: ONLINE_PAYMENT_PAID.id,
  orderId: 601,
  amount: '6850.00',
  currency: 'LKR',
  mode: 'API',
  status: 'PROCESSING',
  reason: 'Customer cancelled before dispatch',
  note: null,
  origin: 'CUSTOMER',
  providerReference: 'FAKE-REF-801',
  providerStatus: 'ACCEPTED',
  requestedByUserId: null,
  confirmedByUserId: null,
  confirmedAt: null,
  createdAt: '2026-12-29T06:00:00Z',
  updatedAt: '2026-12-29T06:00:00Z',
  paymentProvider: 'FAKE',
  paymentProviderReference: ONLINE_PAYMENT_PAID.providerReference,
  escalated: false,
  flagged: false,
};

export const TEST_FLAGGED_REFUND_SUMMARY: RefundSummary = {
  ...TEST_REFUND_SUMMARY,
  id: 802,
  status: 'PROCESSING',
  providerStatus: 'TIMEOUT',
  flagged: true,
  escalated: false,
  reason: 'Gateway timed out on first attempt',
};

export const TEST_ADMIN_ORDER_SNAPSHOT: AdminOrderSnapshot = {
  orderId: 601,
  orderNumber: 'CD-20261228-ONL12345',
  userId: 42,
  status: 'CANCELLED',
  paymentMethod: 'ONLINE',
  currency: 'LKR',
  grandTotal: '6850.00',
  placedAt: '2026-12-28T05:12:00Z',
  confirmedAt: '2026-12-28T05:15:00Z',
  shippedAt: null,
  deliveredAt: null,
  cancelledAt: '2026-12-29T06:00:00Z',
  cancellationReason: 'Customer cancelled before dispatch',
  customerEmail: 'amaya.perera@example.test',
  customerName: 'Amaya Perera',
};

export const TEST_ADMIN_PAYMENT_SUMMARY: AdminPaymentSummary = {
  id: ONLINE_PAYMENT_PAID.id,
  orderId: 601,
  orderNumber: TEST_ADMIN_ORDER_SNAPSHOT.orderNumber,
  customerEmail: 'amaya.perera@example.test',
  provider: 'FAKE',
  providerReference: ONLINE_PAYMENT_PAID.providerReference,
  status: 'REFUND_PENDING',
  amount: '6850.00',
  currency: 'LKR',
  methodDetail: 'VISA',
  failureCode: null,
  failureMessage: null,
  paidAt: '2026-12-28T05:15:00Z',
  refundedAt: null,
  createdAt: '2026-12-28T05:12:00Z',
  updatedAt: '2026-12-29T06:00:00Z',
  stuck: false,
  refundPending: true,
  chargeback: false,
};

export const TEST_ADMIN_PAYMENT_STUCK_SUMMARY: AdminPaymentSummary = {
  ...TEST_ADMIN_PAYMENT_SUMMARY,
  id: 503,
  status: 'PENDING',
  paidAt: null,
  updatedAt: '2026-12-28T05:12:00Z',
  stuck: true,
  refundPending: false,
};

export const TEST_ADMIN_PAYMENT_DETAIL: AdminPaymentDetail = {
  id: ONLINE_PAYMENT_PAID.id,
  orderId: 601,
  provider: 'FAKE',
  providerReference: ONLINE_PAYMENT_PAID.providerReference,
  status: 'REFUND_PENDING',
  amount: '6850.00',
  currency: 'LKR',
  methodDetail: 'VISA',
  redirectUrl: null,
  failureCode: null,
  failureMessage: null,
  providerRefundReference: 'FAKE-REF-801',
  paidAt: '2026-12-28T05:15:00Z',
  refundedAt: null,
  createdAt: '2026-12-28T05:12:00Z',
  updatedAt: '2026-12-29T06:00:00Z',
  stuck: false,
  refundPending: true,
  chargeback: false,
  order: TEST_ADMIN_ORDER_SNAPSHOT,
  attempts: [ONLINE_PAYMENT_PAID],
  events: [
    {
      id: 71,
      provider: 'FAKE',
      providerEventId: 'evt-0001',
      eventType: 'payment.completed',
      signatureVerified: true,
      processingResult: 'PROCESSED',
      payload: '{"status":"COMPLETED"}',
      receivedAt: '2026-12-28T05:15:00Z',
      processedAt: '2026-12-28T05:15:01Z',
    },
  ],
  refunds: [TEST_REFUND_SUMMARY],
};

export const TEST_ADMIN_PAYMENT_DETAIL_PAID: AdminPaymentDetail = {
  ...TEST_ADMIN_PAYMENT_DETAIL,
  status: 'PAID',
  providerRefundReference: null,
  refundPending: false,
  refunds: [],
};

export const TEST_ADMIN_REFUND_DETAIL: AdminRefundDetail = {
  refund: TEST_REFUND_SUMMARY,
  payment: {
    ...ONLINE_PAYMENT_PAID,
    status: 'REFUND_PENDING',
  },
  order: TEST_ADMIN_ORDER_SNAPSHOT,
  history: [
    {
      id: 91,
      action: 'REFUND_REQUESTED',
      actorUserId: null,
      actorEmail: null,
      detail: '{"paymentId":502,"reasonCode":"ORDER_CANCELLED"}',
      createdAt: '2026-12-29T06:00:00Z',
    },
    {
      id: 92,
      action: 'REFUND_ACCEPTED',
      actorUserId: null,
      actorEmail: null,
      detail: '{"providerStatus":"ACCEPTED"}',
      createdAt: '2026-12-29T06:00:01Z',
    },
  ],
};

export const TEST_FLAGGED_REFUND_DETAIL: AdminRefundDetail = {
  ...TEST_ADMIN_REFUND_DETAIL,
  refund: TEST_FLAGGED_REFUND_SUMMARY,
  history: [
    ...TEST_ADMIN_REFUND_DETAIL.history,
    {
      id: 93,
      action: 'REFUND_TIMEOUT',
      actorUserId: null,
      actorEmail: null,
      detail: '{"providerStatus":"TIMEOUT"}',
      createdAt: '2026-12-29T06:00:30Z',
    },
  ],
};

export const TEST_ORDER_ADDRESS = ORDER_ADDRESS_HOME;

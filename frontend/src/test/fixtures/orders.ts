import type { Address } from '../../features/account/model/types';
import type {
  AdminOrderDetail,
  AdminOrderSummary,
} from '../../features/admin/orders/model/types';
import type { CartResponse } from '../../features/cart/model/types';
import type { CheckoutPreviewResponse } from '../../features/checkout/model/types';
import type {
  OrderAddress,
  OrderItem,
  OrderResponse,
  OrderSummary,
  PaymentSummary,
} from '../../features/orders/model/types';

export const TEST_ADDRESS_HOME: Address = {
  id: 101,
  label: 'Home',
  recipientName: 'Amaya Perera',
  phone: '+94771234567',
  line1: '12 Temple Road',
  line2: null,
  province: 'Western',
  district: 'Colombo',
  city: 'Colombo',
  postalCode: '00100',
  countryCode: 'LK',
  isDefaultShipping: true,
  isDefaultBilling: true,
  createdAt: '2026-12-28T05:00:00Z',
  updatedAt: '2026-12-28T05:00:00Z',
};

export const TEST_ADDRESS_WORK: Address = {
  ...TEST_ADDRESS_HOME,
  id: 102,
  label: 'Work',
  line1: '45 Galle Road',
  city: 'Dehiwala',
  postalCode: '10350',
  isDefaultShipping: false,
  isDefaultBilling: false,
};

export const TEST_ADDRESSES: Address[] = [TEST_ADDRESS_HOME, TEST_ADDRESS_WORK];

export const TEST_CART_EMPTY: CartResponse = {
  items: [],
  subtotal: '0.00',
  currency: 'LKR',
  totalQuantity: 0,
};

export const TEST_CART_ITEM = {
  variantId: 2001,
  productId: 101,
  productName: 'Linen Wrap Dress',
  productSlug: 'linen-wrap-dress',
  variantSku: 'LWD-BLUSH-S',
  colorName: 'Blush',
  sizeLabel: 'S',
  imageUrl: null,
  unitPrice: '6500.00',
  quantity: 1,
  lineTotal: '6500.00',
  availability: 'OK' as const,
  availableQuantity: 2,
};

export const TEST_CART_LOW_STOCK_ITEM = {
  ...TEST_CART_ITEM,
  availability: 'LOW_STOCK' as const,
  availableQuantity: 5,
};

export const TEST_CART_INSUFFICIENT_ITEM = {
  ...TEST_CART_ITEM,
  variantId: 2002,
  variantSku: 'LWD-BLUSH-M',
  sizeLabel: 'M',
  quantity: 2,
  lineTotal: '13000.00',
  availability: 'INSUFFICIENT_STOCK' as const,
  availableQuantity: 1,
};

export const TEST_CART_UNAVAILABLE_ITEM = {
  variantId: 2003,
  productId: 101,
  productName: 'Linen Wrap Dress',
  productSlug: 'linen-wrap-dress',
  variantSku: 'LWD-SAGE-L',
  colorName: 'Sage',
  sizeLabel: 'L',
  imageUrl: null,
  unitPrice: '6500.00',
  quantity: 1,
  lineTotal: '6500.00',
  availability: 'UNAVAILABLE' as const,
  availableQuantity: 0,
};

export const TEST_CART_ONE: CartResponse = {
  items: [TEST_CART_ITEM],
  subtotal: '6500.00',
  currency: 'LKR',
  totalQuantity: 1,
};

export const TEST_CART_LOW_STOCK: CartResponse = {
  items: [TEST_CART_LOW_STOCK_ITEM],
  subtotal: '6500.00',
  currency: 'LKR',
  totalQuantity: 1,
};

export const TEST_CART_INSUFFICIENT: CartResponse = {
  items: [TEST_CART_INSUFFICIENT_ITEM],
  subtotal: '13000.00',
  currency: 'LKR',
  totalQuantity: 2,
};

export const TEST_CART_BLOCKED: CartResponse = {
  items: [TEST_CART_ITEM, TEST_CART_UNAVAILABLE_ITEM],
  subtotal: '13000.00',
  currency: 'LKR',
  totalQuantity: 2,
};

export const TEST_PREVIEW_ONE: CheckoutPreviewResponse = {
  items: [TEST_CART_ITEM],
  subtotal: '6500.00',
  shippingFee: '350.00',
  taxTotal: '0.00',
  discountTotal: '0.00',
  grandTotal: '6850.00',
  currency: 'LKR',
  warnings: [],
};

export const TEST_PREVIEW_LOW_STOCK: CheckoutPreviewResponse = {
  ...TEST_PREVIEW_ONE,
  items: [TEST_CART_LOW_STOCK_ITEM],
  warnings: [],
};

export const TEST_PREVIEW_LOW_STOCK_WARNING: CheckoutPreviewResponse = {
  ...TEST_PREVIEW_LOW_STOCK,
  warnings: ['Only 5 left of Linen Wrap Dress (Blush / S).'],
};

export const TEST_PREVIEW_INSUFFICIENT: CheckoutPreviewResponse = {
  ...TEST_PREVIEW_ONE,
  items: [TEST_CART_INSUFFICIENT_ITEM],
  subtotal: '13000.00',
  grandTotal: '13350.00',
  warnings: ['Only 1 units of Linen Wrap Dress (Blush / M) are available.'],
};

export const TEST_PREVIEW_BLOCKED: CheckoutPreviewResponse = {
  ...TEST_PREVIEW_ONE,
  items: [TEST_CART_ITEM, TEST_CART_UNAVAILABLE_ITEM],
  subtotal: '13000.00',
  grandTotal: '13350.00',
  warnings: [
    'Linen Wrap Dress (Sage / L) is unavailable. Remove it from your bag to continue.',
  ],
};

export const ORDER_ADDRESS_HOME: OrderAddress = {
  recipientName: TEST_ADDRESS_HOME.recipientName,
  phone: TEST_ADDRESS_HOME.phone,
  line1: TEST_ADDRESS_HOME.line1,
  line2: TEST_ADDRESS_HOME.line2,
  province: TEST_ADDRESS_HOME.province,
  district: TEST_ADDRESS_HOME.district,
  city: TEST_ADDRESS_HOME.city,
  postalCode: TEST_ADDRESS_HOME.postalCode,
  countryCode: TEST_ADDRESS_HOME.countryCode,
};

export const ORDER_ITEM: OrderItem = {
  id: 701,
  variantId: 2001,
  productName: 'Linen Wrap Dress',
  productSlug: 'linen-wrap-dress',
  variantSku: 'LWD-BLUSH-S',
  colorName: 'Blush',
  sizeLabel: 'S',
  imageUrl: null,
  unitPrice: '6500.00',
  quantity: 1,
  lineTotal: '6500.00',
  reviewEligible: false,
};

export const COD_PAYMENT: PaymentSummary = {
  id: 501,
  provider: 'COD',
  providerReference: 'COD-501',
  status: 'PENDING',
  amount: '6850.00',
  currency: 'LKR',
  methodDetail: 'CASH_ON_DELIVERY',
  redirectUrl: null,
  failureCode: null,
  failureMessage: null,
  paidAt: null,
  refundedAt: null,
  createdAt: '2026-12-28T05:10:00Z',
  updatedAt: '2026-12-28T05:10:00Z',
};

export const ONLINE_ORDER_NUMBER = 'CD-20261228-ONL12345';
export const ONLINE_PAYMENT_REFERENCE = 'FAKE-7A1C2E3D';
export const ONLINE_REDIRECT_URL = `http://localhost:5173/fake-gateway?order=${ONLINE_ORDER_NUMBER}&payment=${ONLINE_PAYMENT_REFERENCE}`;

export const ONLINE_PAYMENT_PENDING: PaymentSummary = {
  id: 502,
  provider: 'FAKE',
  providerReference: ONLINE_PAYMENT_REFERENCE,
  status: 'PENDING',
  amount: '6850.00',
  currency: 'LKR',
  methodDetail: 'ONLINE',
  redirectUrl: ONLINE_REDIRECT_URL,
  failureCode: null,
  failureMessage: null,
  paidAt: null,
  refundedAt: null,
  createdAt: '2026-12-28T05:12:00Z',
  updatedAt: '2026-12-28T05:12:00Z',
};

export const ONLINE_PAYMENT_PAID: PaymentSummary = {
  ...ONLINE_PAYMENT_PENDING,
  status: 'PAID',
  paidAt: '2026-12-28T05:15:00Z',
  updatedAt: '2026-12-28T05:15:00Z',
};

export const ONLINE_PAYMENT_FAILED: PaymentSummary = {
  ...ONLINE_PAYMENT_PENDING,
  status: 'FAILED',
  failureCode: 'DECLINED',
  failureMessage: 'Payment declined',
  updatedAt: '2026-12-28T05:14:00Z',
};

export const TEST_COD_ORDER: OrderResponse = {
  orderNumber: 'CD-20261228-COD12345',
  status: 'PROCESSING',
  paymentMethod: 'COD',
  currency: 'LKR',
  subtotal: '6500.00',
  shippingFee: '350.00',
  taxTotal: '0.00',
  discountTotal: '0.00',
  grandTotal: '6850.00',
  placedAt: '2026-12-28T05:10:00Z',
  confirmedAt: '2026-12-28T05:10:00Z',
  shippedAt: null,
  deliveredAt: null,
  cancelledAt: null,
  cancellationReason: null,
  stockReservedUntil: null,
  carrier: null,
  trackingNumber: null,
  trackingUrl: null,
  shippingAddress: ORDER_ADDRESS_HOME,
  billingAddress: null,
  items: [ORDER_ITEM],
  statusHistory: [
    {
      fromStatus: null,
      toStatus: 'PROCESSING',
      changedByUserId: 42,
      note: 'Cash on delivery order placed.',
      createdAt: '2026-12-28T05:10:00Z',
    },
  ],
  payment: COD_PAYMENT,
};

export const TEST_ONLINE_ORDER_AWAITING: OrderResponse = {
  ...TEST_COD_ORDER,
  orderNumber: ONLINE_ORDER_NUMBER,
  status: 'AWAITING_PAYMENT',
  paymentMethod: 'ONLINE',
  confirmedAt: null,
  stockReservedUntil: '2099-01-01T00:00:00Z',
  statusHistory: [
    {
      fromStatus: null,
      toStatus: 'AWAITING_PAYMENT',
      changedByUserId: 42,
      note: 'Online payment initiated.',
      createdAt: '2026-12-28T05:12:00Z',
    },
  ],
  payment: ONLINE_PAYMENT_PENDING,
};

export const TEST_ONLINE_ORDER_PROCESSING: OrderResponse = {
  ...TEST_ONLINE_ORDER_AWAITING,
  status: 'PROCESSING',
  confirmedAt: '2026-12-28T05:15:00Z',
  statusHistory: [
    ...TEST_ONLINE_ORDER_AWAITING.statusHistory,
    {
      fromStatus: 'AWAITING_PAYMENT',
      toStatus: 'PROCESSING',
      changedByUserId: null,
      note: 'Payment confirmed',
      createdAt: '2026-12-28T05:15:00Z',
    },
  ],
  payment: ONLINE_PAYMENT_PAID,
};

export const TEST_ONLINE_ORDER_FAILED: OrderResponse = {
  ...TEST_ONLINE_ORDER_AWAITING,
  payment: ONLINE_PAYMENT_FAILED,
};

export const TEST_CANCELLED_ORDER: OrderResponse = {
  ...TEST_COD_ORDER,
  status: 'CANCELLED',
  cancelledAt: '2026-12-28T05:11:00Z',
  cancellationReason: 'Changed my mind before dispatch',
  statusHistory: [
    ...TEST_COD_ORDER.statusHistory,
    {
      fromStatus: 'PROCESSING',
      toStatus: 'CANCELLED',
      changedByUserId: 42,
      note: 'Changed my mind before dispatch',
      createdAt: '2026-12-28T05:11:00Z',
    },
  ],
};

export const TEST_SHIPPED_COD_ORDER_CUSTOMER: OrderResponse = {
  ...TEST_COD_ORDER,
  status: 'SHIPPED',
  shippedAt: '2026-12-29T04:00:00Z',
  carrier: 'Pronto Courier',
  trackingNumber: 'PRN-778899',
  trackingUrl: 'https://tracking.example.test/PRN-778899',
  confirmedAt: '2026-12-28T05:10:00Z',
  statusHistory: [
    ...TEST_COD_ORDER.statusHistory,
    {
      fromStatus: 'PROCESSING',
      toStatus: 'SHIPPED',
      changedByUserId: 1,
      note: 'Handed to Pronto Courier',
      createdAt: '2026-12-29T04:00:00Z',
    },
  ],
};

export const TEST_DELIVERED_COD_ORDER_CUSTOMER: OrderResponse = {
  ...TEST_SHIPPED_COD_ORDER_CUSTOMER,
  status: 'DELIVERED',
  deliveredAt: '2026-12-30T08:30:00Z',
  payment: {
    ...COD_PAYMENT,
    status: 'PAID',
    paidAt: '2026-12-30T08:30:00Z',
    updatedAt: '2026-12-30T08:30:00Z',
  },
  statusHistory: [
    ...TEST_SHIPPED_COD_ORDER_CUSTOMER.statusHistory,
    {
      fromStatus: 'SHIPPED',
      toStatus: 'DELIVERED',
      changedByUserId: 1,
      note: 'Cash collected on delivery',
      createdAt: '2026-12-30T08:30:00Z',
    },
  ],
};

export const TEST_CANCELLED_ONLINE_REFUND_PENDING: OrderResponse = {
  ...TEST_ONLINE_ORDER_PROCESSING,
  status: 'CANCELLED',
  cancelledAt: '2026-12-29T06:00:00Z',
  cancellationReason: 'Found a better fit',
  payment: {
    ...ONLINE_PAYMENT_PAID,
    status: 'REFUND_PENDING',
    updatedAt: '2026-12-29T06:00:00Z',
  },
  statusHistory: [
    ...TEST_ONLINE_ORDER_PROCESSING.statusHistory,
    {
      fromStatus: 'PROCESSING',
      toStatus: 'CANCELLED',
      changedByUserId: 42,
      note: 'Found a better fit',
      createdAt: '2026-12-29T06:00:00Z',
    },
  ],
};

export const TEST_CANCELLED_ONLINE_REFUNDED: OrderResponse = {
  ...TEST_CANCELLED_ONLINE_REFUND_PENDING,
  payment: {
    ...ONLINE_PAYMENT_PAID,
    status: 'REFUNDED',
    refundedAt: '2026-12-29T07:15:00Z',
    updatedAt: '2026-12-29T07:15:00Z',
  },
};

export const TEST_ORDER_SUMMARIES: OrderSummary[] = [
  {
    orderNumber: 'CD-20261228-COD12345',
    status: 'PROCESSING',
    paymentMethod: 'COD',
    currency: 'LKR',
    grandTotal: '6850.00',
    totalQuantity: 1,
    placedAt: '2026-12-28T05:10:00Z',
    stockReservedUntil: null,
    paymentStatus: 'PENDING',
  },
  {
    orderNumber: ONLINE_ORDER_NUMBER,
    status: 'AWAITING_PAYMENT',
    paymentMethod: 'ONLINE',
    currency: 'LKR',
    grandTotal: '6850.00',
    totalQuantity: 1,
    placedAt: '2026-12-28T05:12:00Z',
    stockReservedUntil: '2099-01-01T00:00:00Z',
    paymentStatus: 'PENDING',
  },
];

export const TEST_ADMIN_ORDER_SUMMARY: AdminOrderSummary = {
  orderNumber: 'CD-20261228-COD12345',
  status: 'PROCESSING',
  paymentMethod: 'COD',
  currency: 'LKR',
  grandTotal: '6850.00',
  totalQuantity: 1,
  placedAt: '2026-12-28T05:10:00Z',
  stockReservedUntil: null,
  userId: 42,
  customerEmail: 'amaya.perera@example.test',
  customerName: 'Amaya Perera',
};

export const TEST_ADMIN_ORDER_DETAIL: AdminOrderDetail = {
  orderNumber: TEST_COD_ORDER.orderNumber,
  status: TEST_COD_ORDER.status,
  paymentMethod: TEST_COD_ORDER.paymentMethod,
  currency: TEST_COD_ORDER.currency,
  subtotal: TEST_COD_ORDER.subtotal,
  shippingFee: TEST_COD_ORDER.shippingFee,
  taxTotal: TEST_COD_ORDER.taxTotal,
  discountTotal: TEST_COD_ORDER.discountTotal,
  grandTotal: TEST_COD_ORDER.grandTotal,
  placedAt: TEST_COD_ORDER.placedAt,
  confirmedAt: TEST_COD_ORDER.confirmedAt,
  shippedAt: TEST_COD_ORDER.shippedAt,
  deliveredAt: TEST_COD_ORDER.deliveredAt,
  cancelledAt: TEST_COD_ORDER.cancelledAt,
  cancellationReason: TEST_COD_ORDER.cancellationReason,
  stockReservedUntil: TEST_COD_ORDER.stockReservedUntil,
  carrier: TEST_COD_ORDER.carrier,
  trackingNumber: TEST_COD_ORDER.trackingNumber,
  trackingUrl: TEST_COD_ORDER.trackingUrl,
  customer: {
    userId: 42,
    email: 'amaya.perera@example.test',
    firstName: 'Amaya',
    lastName: 'Perera',
    phone: '+94771234567',
  },
  shippingAddress: TEST_COD_ORDER.shippingAddress,
  billingAddress: TEST_COD_ORDER.billingAddress,
  items: TEST_COD_ORDER.items,
  payments: [COD_PAYMENT],
  refunds: [],
  statusHistory: TEST_COD_ORDER.statusHistory,
  stockMovements: [
    {
      id: 901,
      variantId: 2001,
      type: 'RESERVATION',
      onHandDelta: 0,
      reservedDelta: 1,
      reason: 'Order CD-20261228-COD12345',
      actorUserId: 42,
      createdAt: '2026-12-28T05:10:00Z',
    },
  ],
};

export const TEST_SHIPPED_COD_ORDER: AdminOrderDetail = {
  ...TEST_ADMIN_ORDER_DETAIL,
  status: 'SHIPPED',
  shippedAt: '2026-12-29T04:00:00Z',
  carrier: 'Pronto Courier',
  trackingNumber: 'PRN-778899',
  trackingUrl: 'https://tracking.example.test/PRN-778899',
  statusHistory: [
    ...TEST_ADMIN_ORDER_DETAIL.statusHistory,
    {
      fromStatus: 'PROCESSING',
      toStatus: 'SHIPPED',
      changedByUserId: 1,
      note: 'Handed to Pronto Courier',
      createdAt: '2026-12-29T04:00:00Z',
    },
  ],
};

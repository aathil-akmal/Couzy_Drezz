import { http, HttpResponse } from 'msw';
import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import { CUSTOMER_SESSION } from '../../../test/fixtures/auth';
import {
  ONLINE_PAYMENT_PENDING,
  ONLINE_PAYMENT_REFERENCE,
  ONLINE_REDIRECT_URL,
  TEST_CANCELLED_ONLINE_REFUND_PENDING,
  TEST_CANCELLED_ONLINE_REFUNDED,
  TEST_CANCELLED_ORDER,
  TEST_COD_ORDER,
  TEST_DELIVERED_COD_ORDER_CUSTOMER,
  TEST_ONLINE_ORDER_AWAITING,
  TEST_ONLINE_ORDER_PROCESSING,
  TEST_ORDER_SUMMARIES,
  TEST_SHIPPED_COD_ORDER_CUSTOMER,
} from '../../../test/fixtures/orders';
import { pageOf } from '../../../test/fixtures/catalog';
import { problemResponse } from '../../../test/mocks/handlers';
import { server } from '../../../test/mocks/server';
import { renderApp } from '../../../test/renderApp';

function mockAuthenticated() {
  server.use(
    http.post('*/api/v1/auth/refresh', () =>
      HttpResponse.json(CUSTOMER_SESSION),
    ),
  );
}

describe('OrdersPage', () => {
  it('lists the customer orders and filters by status', async () => {
    const user = userEvent.setup();
    mockAuthenticated();
    const statuses: (string | null)[] = [];
    server.use(
      http.get('*/api/v1/account/orders', ({ request }) => {
        const url = new URL(request.url);
        const status = url.searchParams.get('status');
        statuses.push(status);
        const items = status
          ? TEST_ORDER_SUMMARIES.filter((order) => order.status === status)
          : TEST_ORDER_SUMMARIES;
        return HttpResponse.json(pageOf(items, { page: 1, pageSize: 10 }));
      }),
    );
    renderApp({ initialEntry: '/account/orders' });

    expect(
      await screen.findByRole('heading', { name: 'Your orders' }),
    ).toBeInTheDocument();
    expect(
      await screen.findByRole('link', { name: TEST_COD_ORDER.orderNumber }),
    ).toHaveAttribute(
      'href',
      `/account/orders/${encodeURIComponent(TEST_COD_ORDER.orderNumber)}`,
    );
    expect(
      screen.getByRole('link', {
        name: TEST_ONLINE_ORDER_AWAITING.orderNumber,
      }),
    ).toBeInTheDocument();
    expect(screen.getAllByText(/Payment: Pending/)).toHaveLength(2);

    await user.selectOptions(
      screen.getByLabelText('Status'),
      'AWAITING_PAYMENT',
    );

    await waitFor(() => {
      expect(statuses).toContain('AWAITING_PAYMENT');
    });
    expect(
      await screen.findByRole('link', {
        name: TEST_ONLINE_ORDER_AWAITING.orderNumber,
      }),
    ).toBeInTheDocument();
    await waitFor(() => {
      expect(
        screen.queryByRole('link', { name: TEST_COD_ORDER.orderNumber }),
      ).toBeNull();
    });
  });

  it('shows an empty state when the customer has no orders', async () => {
    mockAuthenticated();
    server.use(
      http.get('*/api/v1/account/orders', () =>
        HttpResponse.json(pageOf([], { page: 1, pageSize: 10 })),
      ),
    );
    renderApp({ initialEntry: '/account/orders' });

    expect(await screen.findByText('No orders yet')).toBeInTheDocument();
  });
});

describe('OrderDetailPage', () => {
  it('shows confirmation, items, addresses, payment and timeline for a placed COD order', async () => {
    mockAuthenticated();
    server.use(
      http.get('*/api/v1/account/orders/:orderNumber', () =>
        HttpResponse.json(TEST_COD_ORDER),
      ),
    );
    renderApp({
      initialEntry: `/account/orders/${TEST_COD_ORDER.orderNumber}?placed=1`,
    });

    expect(
      await screen.findByRole('heading', { name: TEST_COD_ORDER.orderNumber }),
    ).toBeInTheDocument();
    expect(
      screen.getByText(
        'Thank you! Your order is confirmed and being prepared.',
      ),
    ).toBeInTheDocument();
    expect(
      screen.getByRole('link', { name: 'Linen Wrap Dress' }),
    ).toHaveAttribute('href', '/product/linen-wrap-dress');
    expect(screen.getAllByText('LKR 6,850.00').length).toBeGreaterThan(0);
    expect(screen.getByText(/12 Temple Road/)).toBeInTheDocument();
    expect(
      screen.getByText(/Billing address is the same as shipping/),
    ).toBeInTheDocument();
    expect(screen.getAllByText(/Cash on delivery/).length).toBeGreaterThan(0);
    expect(
      screen.getAllByText('Processing', { selector: 'span' }).length,
    ).toBeGreaterThan(0);
    expect(
      screen.getByText(/Tracking details appear here/),
    ).toBeInTheDocument();
    expect(
      screen.getByRole('heading', { name: 'Cancel this order' }),
    ).toBeInTheDocument();
  });

  it('cancels a cancellable order with an optional reason', async () => {
    const user = userEvent.setup();
    mockAuthenticated();
    let cancelBody: Record<string, unknown> | null = null;
    let cancelled = false;
    server.use(
      http.get('*/api/v1/account/orders/:orderNumber', () =>
        HttpResponse.json(cancelled ? TEST_CANCELLED_ORDER : TEST_COD_ORDER),
      ),
      http.post(
        '*/api/v1/account/orders/:orderNumber/cancel',
        async ({ request }) => {
          cancelBody = (await request.json()) as Record<string, unknown>;
          cancelled = true;
          return HttpResponse.json(TEST_CANCELLED_ORDER);
        },
      ),
    );
    renderApp({
      initialEntry: `/account/orders/${TEST_COD_ORDER.orderNumber}`,
    });

    await user.click(
      await screen.findByRole('button', { name: 'Cancel order' }),
    );
    await user.type(
      screen.getByLabelText('Reason (optional)'),
      'Changed my mind before dispatch',
    );
    await user.click(
      screen.getByRole('button', { name: 'Confirm cancellation' }),
    );

    expect(
      await screen.findByText(
        'Your order has been cancelled and reserved stock released.',
      ),
    ).toBeInTheDocument();
    expect(cancelBody).toEqual({ reason: 'Changed my mind before dispatch' });
    expect(
      screen.getByText('Cancelled', { selector: 'span' }),
    ).toBeInTheDocument();
    expect(
      screen.queryByRole('heading', { name: 'Cancel this order' }),
    ).toBeNull();
  });

  it('shows a server state error when cancellation is rejected', async () => {
    const user = userEvent.setup();
    mockAuthenticated();
    server.use(
      http.get('*/api/v1/account/orders/:orderNumber', () =>
        HttpResponse.json(TEST_COD_ORDER),
      ),
      http.post('*/api/v1/account/orders/:orderNumber/cancel', () =>
        problemResponse({
          code: 'INVALID_STATE_TRANSITION',
          status: 409,
          title: 'Invalid state transition',
          detail: 'Order can no longer be cancelled.',
        }),
      ),
    );
    renderApp({
      initialEntry: `/account/orders/${TEST_COD_ORDER.orderNumber}`,
    });

    await user.click(
      await screen.findByRole('button', { name: 'Cancel order' }),
    );
    await user.click(
      screen.getByRole('button', { name: 'Confirm cancellation' }),
    );

    expect(
      await screen.findByText('Order can no longer be cancelled.'),
    ).toBeInTheDocument();
  });

  it('shows the hold countdown and retries payment with an Idempotency-Key', async () => {
    const user = userEvent.setup();
    mockAuthenticated();
    const keys: (string | null)[] = [];
    server.use(
      http.get('*/api/v1/account/orders/:orderNumber', () =>
        HttpResponse.json(TEST_ONLINE_ORDER_AWAITING),
      ),
      http.post(
        '*/api/v1/account/orders/:orderNumber/payments',
        ({ request }) => {
          keys.push(request.headers.get('idempotency-key'));
          return HttpResponse.json(
            {
              orderNumber: TEST_ONLINE_ORDER_AWAITING.orderNumber,
              stockReservedUntil: TEST_ONLINE_ORDER_AWAITING.stockReservedUntil,
              payment: {
                ...ONLINE_PAYMENT_PENDING,
                redirectUrl: ONLINE_REDIRECT_URL,
              },
            },
            { status: 201 },
          );
        },
      ),
    );
    const { router } = renderApp({
      initialEntry: `/account/orders/${TEST_ONLINE_ORDER_AWAITING.orderNumber}`,
    });

    expect(
      await screen.findByRole('heading', { name: 'Complete your payment' }),
    ).toBeInTheDocument();
    expect(
      screen.getByText(/Stock is reserved for you for/),
    ).toBeInTheDocument();
    expect(
      screen.getByRole('link', { name: 'Continue to payment' }),
    ).toHaveAttribute(
      'href',
      `/fake-gateway?order=${TEST_ONLINE_ORDER_AWAITING.orderNumber}&payment=${ONLINE_PAYMENT_REFERENCE}`,
    );

    await user.click(screen.getByRole('button', { name: 'Retry payment' }));

    await waitFor(() => {
      expect(router.state.location.pathname).toBe('/fake-gateway');
    });
    expect(router.state.location.search).toBe(
      `?order=${TEST_ONLINE_ORDER_AWAITING.orderNumber}&payment=${ONLINE_PAYMENT_REFERENCE}`,
    );
    expect(keys).toHaveLength(1);
    expect(keys[0]).toBeTruthy();
  });

  it('offers cancellation with refund explanation for a paid online order in PROCESSING', async () => {
    mockAuthenticated();
    server.use(
      http.get('*/api/v1/account/orders/:orderNumber', () =>
        HttpResponse.json(TEST_ONLINE_ORDER_PROCESSING),
      ),
    );
    renderApp({
      initialEntry: `/account/orders/${TEST_ONLINE_ORDER_PROCESSING.orderNumber}`,
    });

    expect(
      await screen.findByRole('heading', {
        name: TEST_ONLINE_ORDER_PROCESSING.orderNumber,
      }),
    ).toBeInTheDocument();
    expect(
      screen.getByText(
        /You can cancel it before it ships and a full refund will be started automatically/,
      ),
    ).toBeInTheDocument();
    expect(
      screen.getByRole('heading', { name: 'Cancel this order' }),
    ).toBeInTheDocument();
    expect(
      screen.getByText(
        /a full refund will be started to your original payment method/,
      ),
    ).toBeInTheDocument();
    expect(
      screen.queryByText(
        /Cancellation after payment is handled by customer care/,
      ),
    ).toBeNull();
    expect(
      screen.queryByRole('heading', { name: 'Complete your payment' }),
    ).toBeNull();
  });

  it('cancels a paid online order and explains the pending refund', async () => {
    const user = userEvent.setup();
    mockAuthenticated();
    let cancelled = false;
    server.use(
      http.get('*/api/v1/account/orders/:orderNumber', () =>
        HttpResponse.json(
          cancelled
            ? TEST_CANCELLED_ONLINE_REFUND_PENDING
            : TEST_ONLINE_ORDER_PROCESSING,
        ),
      ),
      http.post('*/api/v1/account/orders/:orderNumber/cancel', () => {
        cancelled = true;
        return HttpResponse.json(TEST_CANCELLED_ONLINE_REFUND_PENDING);
      }),
    );
    renderApp({
      initialEntry: `/account/orders/${TEST_ONLINE_ORDER_PROCESSING.orderNumber}`,
    });

    await user.click(
      await screen.findByRole('button', { name: 'Cancel order' }),
    );
    await user.type(
      screen.getByLabelText('Reason (optional)'),
      'Found a better fit',
    );
    await user.click(
      screen.getByRole('button', { name: 'Confirm cancellation' }),
    );

    expect(
      await screen.findByText(
        'Your order has been cancelled, reserved stock released and a full refund is being processed.',
      ),
    ).toBeInTheDocument();
    expect(
      screen.getAllByText(/A full refund is being processed/).length,
    ).toBeGreaterThan(0);
    expect(
      screen.getByText(/Refund pending: a full refund of/),
    ).toBeInTheDocument();
    expect(
      screen.queryByRole('heading', { name: 'Cancel this order' }),
    ).toBeNull();
  });

  it('shows shipped tracking and the delivered confirmation', async () => {
    mockAuthenticated();
    let current = TEST_SHIPPED_COD_ORDER_CUSTOMER;
    server.use(
      http.get('*/api/v1/account/orders/:orderNumber', () =>
        HttpResponse.json(current),
      ),
    );
    const view = renderApp({
      initialEntry: `/account/orders/${TEST_SHIPPED_COD_ORDER_CUSTOMER.orderNumber}`,
    });

    expect(
      await screen.findByText(
        /Your order has shipped with Pronto Courier \(tracking PRN-778899\)/,
      ),
    ).toBeInTheDocument();
    expect(
      screen.getByRole('link', { name: 'Open carrier tracking' }),
    ).toHaveAttribute('href', 'https://tracking.example.test/PRN-778899');
    expect(screen.getByText('PRN-778899')).toBeInTheDocument();
    expect(
      screen.queryByRole('heading', { name: 'Cancel this order' }),
    ).toBeNull();
    view.unmount();

    current = TEST_DELIVERED_COD_ORDER_CUSTOMER;
    renderApp({
      initialEntry: `/account/orders/${TEST_DELIVERED_COD_ORDER_CUSTOMER.orderNumber}`,
    });
    expect(
      await screen.findByText(/Delivered on.*Thank you for shopping/),
    ).toBeInTheDocument();
    expect(
      screen.getAllByText('Delivered', { selector: 'span' }).length,
    ).toBeGreaterThan(0);
    expect(screen.getAllByText('Paid').length).toBeGreaterThan(0);
  });

  it('shows refunded wording on a cancelled online order once the refund completes', async () => {
    mockAuthenticated();
    server.use(
      http.get('*/api/v1/account/orders/:orderNumber', () =>
        HttpResponse.json(TEST_CANCELLED_ONLINE_REFUNDED),
      ),
    );
    renderApp({
      initialEntry: `/account/orders/${TEST_CANCELLED_ONLINE_REFUNDED.orderNumber}`,
    });

    expect(
      await screen.findByText(/Your payment has been refunded in full on .*\./),
    ).toBeInTheDocument();
    expect(
      screen.getByText(/This payment has been refunded in full/),
    ).toBeInTheDocument();
    expect(screen.getAllByText('Refunded').length).toBeGreaterThan(0);
    expect(screen.queryByText(/Refund pending:/)).toBeNull();
  });

  it('shows a not-found error for an unavailable order', async () => {
    mockAuthenticated();
    server.use(
      http.get('*/api/v1/account/orders/:orderNumber', () =>
        problemResponse({
          code: 'RESOURCE_NOT_FOUND',
          status: 404,
          title: 'Not found',
          detail: 'Order not found.',
        }),
      ),
    );
    renderApp({ initialEntry: '/account/orders/CD-UNKNOWN-0001' });

    expect(
      await screen.findByText("We couldn't load this order."),
    ).toBeInTheDocument();
    expect(
      screen.getByText(/couldn.t find what you were looking for/),
    ).toBeInTheDocument();
  });
});

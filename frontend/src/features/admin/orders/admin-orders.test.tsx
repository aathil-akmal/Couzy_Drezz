import { http, HttpResponse } from 'msw';
import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import { ADMIN_SESSION } from '../../../test/fixtures/auth';
import { pageOf } from '../../../test/fixtures/catalog';
import {
  TEST_ADMIN_ORDER_DETAIL,
  TEST_ADMIN_ORDER_SUMMARY,
  TEST_SHIPPED_COD_ORDER,
} from '../../../test/fixtures/orders';
import { problemResponse } from '../../../test/mocks/handlers';
import { server } from '../../../test/mocks/server';
import { renderApp } from '../../../test/renderApp';

function mockAdmin() {
  server.use(
    http.post('*/api/v1/auth/refresh', () => HttpResponse.json(ADMIN_SESSION)),
  );
}

describe('AdminOrdersPage', () => {
  it('loads the default PROCESSING oldest-first queue and shows order rows', async () => {
    mockAdmin();
    const requests: URLSearchParams[] = [];
    server.use(
      http.get('*/api/v1/admin/orders', ({ request }) => {
        requests.push(new URL(request.url).searchParams);
        return HttpResponse.json(
          pageOf([TEST_ADMIN_ORDER_SUMMARY], { page: 1, pageSize: 20 }),
        );
      }),
    );
    renderApp({ initialEntry: '/admin/orders' });

    expect(
      await screen.findByRole('heading', { name: 'Order queue' }),
    ).toBeInTheDocument();
    const table = await screen.findByRole('table');
    expect(
      within(table).getByRole('link', {
        name: TEST_ADMIN_ORDER_SUMMARY.orderNumber,
      }),
    ).toHaveAttribute(
      'href',
      `/admin/orders/${encodeURIComponent(TEST_ADMIN_ORDER_SUMMARY.orderNumber)}`,
    );
    expect(within(table).getByText('Amaya Perera')).toBeInTheDocument();
    expect(
      within(table).getByText('amaya.perera@example.test'),
    ).toBeInTheDocument();
    expect(within(table).getByText('Cash on delivery')).toBeInTheDocument();

    expect(requests[0]?.get('status')).toBe('PROCESSING');
    expect(requests[0]?.get('sort')).toBe('oldest');
    expect(requests[0]?.get('page')).toBe('1');
    expect(requests[0]?.get('pageSize')).toBe('20');
  });

  it('applies filters and resets to the default queue', async () => {
    const user = userEvent.setup();
    mockAdmin();
    const requests: URLSearchParams[] = [];
    server.use(
      http.get('*/api/v1/admin/orders', ({ request }) => {
        requests.push(new URL(request.url).searchParams);
        return HttpResponse.json(
          pageOf([TEST_ADMIN_ORDER_SUMMARY], { page: 1, pageSize: 20 }),
        );
      }),
    );
    renderApp({ initialEntry: '/admin/orders' });

    await screen.findByRole('table');

    await user.selectOptions(screen.getByLabelText('Status'), 'ALL');
    await user.selectOptions(screen.getByLabelText('Payment method'), 'ONLINE');
    await user.selectOptions(screen.getByLabelText('Sort'), 'newest');
    await user.type(screen.getByLabelText('Search'), 'CD-2026');
    await user.type(screen.getByLabelText('Placed from'), '2026-12-01');
    await user.type(screen.getByLabelText('Placed to'), '2026-12-31');
    await user.click(screen.getByRole('button', { name: 'Apply filters' }));

    await waitFor(() => {
      expect(requests).toHaveLength(2);
    });
    const applied = requests[1];
    expect(applied?.get('status')).toBe('ALL');
    expect(applied?.get('paymentMethod')).toBe('ONLINE');
    expect(applied?.get('sort')).toBe('newest');
    expect(applied?.get('q')).toBe('CD-2026');
    expect(applied?.get('from')).toBe('2026-12-01');
    expect(applied?.get('to')).toBe('2026-12-31');
    expect(applied?.get('page')).toBe('1');

    await user.click(
      screen.getByRole('button', { name: 'Reset to default queue' }),
    );

    await waitFor(() => {
      expect(requests).toHaveLength(3);
    });
    expect(requests[2]?.get('status')).toBe('PROCESSING');
    expect(requests[2]?.get('sort')).toBe('oldest');
    expect(requests[2]?.has('paymentMethod')).toBe(false);
    expect(requests[2]?.has('q')).toBe(false);
    expect(screen.getByLabelText('Status')).toHaveValue('PROCESSING');
  });

  it('shows an empty state offering to reset the filters', async () => {
    mockAdmin();
    server.use(
      http.get('*/api/v1/admin/orders', () =>
        HttpResponse.json(pageOf([], { page: 1, pageSize: 20 })),
      ),
    );
    renderApp({ initialEntry: '/admin/orders' });

    expect(
      await screen.findByText('No orders match these filters'),
    ).toBeInTheDocument();
  });

  it('shows a server error with retry when loading fails', async () => {
    mockAdmin();
    server.use(
      http.get('*/api/v1/admin/orders', () =>
        problemResponse({
          code: 'INTERNAL_ERROR',
          status: 500,
          title: 'Internal error',
          detail: 'Could not load the queue.',
        }),
      ),
    );
    renderApp({ initialEntry: '/admin/orders' });

    expect(
      await screen.findByText("We couldn't load the order queue."),
    ).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Try again' })).toBeEnabled();
  });
});

function mockOrderDetail(detail = TEST_ADMIN_ORDER_DETAIL) {
  const state = { detail };
  server.use(
    http.get('*/api/v1/admin/orders/:orderNumber', () =>
      HttpResponse.json(state.detail),
    ),
  );
  return state;
}

describe('AdminOrderDetailPage', () => {
  it('shows customer, items, payments, history, stock movements and allowed actions', async () => {
    mockAdmin();
    mockOrderDetail();
    renderApp({
      initialEntry: `/admin/orders/${TEST_ADMIN_ORDER_DETAIL.orderNumber}`,
    });

    expect(
      await screen.findByRole('heading', {
        name: TEST_ADMIN_ORDER_DETAIL.orderNumber,
      }),
    ).toBeInTheDocument();
    expect(
      screen.getByRole('heading', { name: 'Order actions' }),
    ).toBeInTheDocument();
    expect(screen.queryByText(/Read-only view\./)).toBeNull();
    expect(
      screen.getByRole('heading', { name: 'Customer' }),
    ).toBeInTheDocument();
    expect(screen.getByText('Amaya Perera')).toBeInTheDocument();
    expect(screen.getByText('amaya.perera@example.test')).toBeInTheDocument();
    expect(screen.getByText('Linen Wrap Dress')).toBeInTheDocument();
    expect(
      screen.getByRole('heading', { name: 'Payment attempts' }),
    ).toBeInTheDocument();
    expect(screen.getByText('COD-501')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: '#501' })).toHaveAttribute(
      'href',
      '/admin/payments/501',
    );
    expect(
      screen.getByRole('heading', { name: 'Status history' }),
    ).toBeInTheDocument();
    expect(
      screen.getByRole('heading', { name: 'Stock movements' }),
    ).toBeInTheDocument();
    expect(screen.getByText(/RESERVATION - variant #2001/)).toBeInTheDocument();
    expect(screen.getByText(/12 Temple Road/)).toBeInTheDocument();

    // PROCESSING COD order: ship and cancel are allowed, delivery is not yet.
    expect(
      screen.getByRole('button', { name: 'Ship order' }),
    ).toBeInTheDocument();
    expect(
      screen.getByRole('button', { name: 'Cancel order' }),
    ).toBeInTheDocument();
    expect(
      screen.queryByRole('button', { name: 'Mark as delivered' }),
    ).toBeNull();
    expect(
      screen.queryByRole('button', { name: 'Record refused COD' }),
    ).toBeNull();
  });

  it('ships an order with carrier, tracking number and optional URL', async () => {
    const user = userEvent.setup();
    mockAdmin();
    const state = mockOrderDetail();
    let shipBody: Record<string, unknown> | null = null;
    server.use(
      http.post(
        '*/api/v1/admin/orders/:orderNumber/ship',
        async ({ request }) => {
          shipBody = (await request.json()) as Record<string, unknown>;
          state.detail = {
            ...TEST_SHIPPED_COD_ORDER,
            carrier: String(shipBody['carrier']),
            trackingNumber: String(shipBody['trackingNumber']),
            trackingUrl: String(shipBody['trackingUrl']),
          };
          return HttpResponse.json(state.detail);
        },
      ),
    );
    renderApp({
      initialEntry: `/admin/orders/${TEST_ADMIN_ORDER_DETAIL.orderNumber}`,
    });

    await user.click(await screen.findByRole('button', { name: 'Ship order' }));
    const dialog = screen.getByRole('dialog', { name: 'Ship order' });
    await user.click(
      within(dialog).getByRole('button', { name: 'Confirm shipment' }),
    );
    expect(
      within(dialog).getByText('Carrier is required.'),
    ).toBeInTheDocument();
    expect(
      within(dialog).getByText('Tracking number is required.'),
    ).toBeInTheDocument();

    await user.type(within(dialog).getByLabelText('Carrier'), 'Pronto Courier');
    await user.type(
      within(dialog).getByLabelText('Tracking number'),
      'PRN-778899',
    );
    await user.type(
      within(dialog).getByLabelText('Tracking URL (optional)'),
      'https://tracking.example.test/PRN-778899',
    );
    await user.click(
      within(dialog).getByRole('button', { name: 'Confirm shipment' }),
    );

    expect(
      await screen.findByText(
        'Order marked as shipped. Reserved stock has been converted to a sale.',
      ),
    ).toBeInTheDocument();
    expect(shipBody).toEqual({
      carrier: 'Pronto Courier',
      trackingNumber: 'PRN-778899',
      trackingUrl: 'https://tracking.example.test/PRN-778899',
    });
    expect(screen.queryByRole('dialog')).toBeNull();
    expect(
      screen.getByRole('button', { name: 'Mark as delivered' }),
    ).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Ship order' })).toBeNull();
  });

  it('requires the COD cash-collected confirmation before delivering', async () => {
    const user = userEvent.setup();
    mockAdmin();
    const state = mockOrderDetail(TEST_SHIPPED_COD_ORDER);
    let deliverBody: Record<string, unknown> | null = null;
    server.use(
      http.post(
        '*/api/v1/admin/orders/:orderNumber/deliver',
        async ({ request }) => {
          deliverBody = (await request.json()) as Record<string, unknown>;
          state.detail = {
            ...TEST_SHIPPED_COD_ORDER,
            status: 'DELIVERED',
            deliveredAt: '2026-12-30T08:30:00Z',
            payments: [
              {
                ...TEST_SHIPPED_COD_ORDER.payments[0]!,
                status: 'PAID',
                paidAt: '2026-12-30T08:30:00Z',
              },
            ],
          };
          return HttpResponse.json(state.detail);
        },
      ),
    );
    renderApp({
      initialEntry: `/admin/orders/${TEST_SHIPPED_COD_ORDER.orderNumber}`,
    });

    expect(
      await screen.findByRole('button', { name: 'Record refused COD' }),
    ).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Ship order' })).toBeNull();
    await user.click(screen.getByRole('button', { name: 'Mark as delivered' }));
    const dialog = screen.getByRole('dialog', { name: 'Mark as delivered' });
    const confirmButton = within(dialog).getByRole('button', {
      name: 'Confirm delivery',
    });
    expect(confirmButton).toBeDisabled();

    await user.click(
      within(dialog).getByLabelText('Cash collected from customer'),
    );
    expect(confirmButton).toBeEnabled();
    await user.click(confirmButton);

    expect(
      await screen.findByText(
        'Order marked as delivered and cash payment recorded as paid.',
      ),
    ).toBeInTheDocument();
    expect(deliverBody).toEqual({ codCollected: true });
    expect(
      screen.getByText(/No further fulfilment actions are available/),
    ).toBeInTheDocument();
  });

  it('delivers a paid online order without a COD cash checkbox', async () => {
    const user = userEvent.setup();
    mockAdmin();
    const shippedOnline = {
      ...TEST_SHIPPED_COD_ORDER,
      paymentMethod: 'ONLINE' as const,
    };
    const state = mockOrderDetail(shippedOnline);
    let deliverBody: Record<string, unknown> | null = null;
    server.use(
      http.post(
        '*/api/v1/admin/orders/:orderNumber/deliver',
        async ({ request }) => {
          deliverBody = (await request.json()) as Record<string, unknown>;
          state.detail = { ...shippedOnline, status: 'DELIVERED' };
          return HttpResponse.json(state.detail);
        },
      ),
    );
    renderApp({
      initialEntry: `/admin/orders/${shippedOnline.orderNumber}`,
    });

    expect(
      screen.queryByRole('button', { name: 'Record refused COD' }),
    ).toBeNull();
    await user.click(
      await screen.findByRole('button', { name: 'Mark as delivered' }),
    );
    const dialog = screen.getByRole('dialog', { name: 'Mark as delivered' });
    expect(
      within(dialog).queryByLabelText('Cash collected from customer'),
    ).toBeNull();
    expect(
      within(dialog).getByRole('button', { name: 'Confirm delivery' }),
    ).toBeEnabled();
    await user.click(
      within(dialog).getByRole('button', { name: 'Confirm delivery' }),
    );

    expect(
      await screen.findByText('Order marked as delivered.'),
    ).toBeInTheDocument();
    expect(deliverBody).toEqual({});
  });

  it('requires a cancel reason and shows an inline 409 error', async () => {
    const user = userEvent.setup();
    mockAdmin();
    mockOrderDetail();
    server.use(
      http.post('*/api/v1/admin/orders/:orderNumber/cancel', () =>
        problemResponse({
          code: 'INVALID_STATE_TRANSITION',
          status: 409,
          title: 'Invalid state transition',
          detail:
            'The order has already shipped and can no longer be cancelled.',
        }),
      ),
    );
    renderApp({
      initialEntry: `/admin/orders/${TEST_ADMIN_ORDER_DETAIL.orderNumber}`,
    });

    await user.click(
      await screen.findByRole('button', { name: 'Cancel order' }),
    );
    const dialog = screen.getByRole('dialog', { name: 'Cancel order' });
    await user.click(
      within(dialog).getByRole('button', { name: 'Confirm cancellation' }),
    );
    expect(within(dialog).getByText('Reason is required.')).toBeInTheDocument();

    await user.type(within(dialog).getByLabelText('Reason'), 'Out of stock');
    await user.click(
      within(dialog).getByRole('button', { name: 'Confirm cancellation' }),
    );
    expect(
      await within(dialog).findByText(
        'The order has already shipped and can no longer be cancelled.',
      ),
    ).toBeInTheDocument();
    expect(
      screen.getByRole('dialog', { name: 'Cancel order' }),
    ).toBeInTheDocument();
  });

  it('records a refused COD parcel only from SHIPPED with refusedCod=true', async () => {
    const user = userEvent.setup();
    mockAdmin();
    const state = mockOrderDetail(TEST_SHIPPED_COD_ORDER);
    let cancelBody: Record<string, unknown> | null = null;
    server.use(
      http.post(
        '*/api/v1/admin/orders/:orderNumber/cancel',
        async ({ request }) => {
          cancelBody = (await request.json()) as Record<string, unknown>;
          state.detail = {
            ...TEST_SHIPPED_COD_ORDER,
            status: 'CANCELLED',
            cancelledAt: '2026-12-30T10:00:00Z',
            cancellationReason: String(cancelBody['reason']),
          };
          return HttpResponse.json(state.detail);
        },
      ),
    );
    renderApp({
      initialEntry: `/admin/orders/${TEST_SHIPPED_COD_ORDER.orderNumber}`,
    });

    await user.click(
      await screen.findByRole('button', { name: 'Record refused COD' }),
    );
    const dialog = screen.getByRole('dialog', {
      name: 'Record refused COD',
    });
    await user.type(
      within(dialog).getByLabelText('Reason'),
      'Customer refused parcel at the door',
    );
    await user.click(
      within(dialog).getByRole('button', { name: 'Confirm refused COD' }),
    );

    expect(
      await screen.findByText(/Refused cash-on-delivery parcel recorded/),
    ).toBeInTheDocument();
    expect(cancelBody).toEqual({
      reason: 'Customer refused parcel at the door',
      refusedCod: true,
    });
  });

  it('offers only cancellation for AWAITING_PAYMENT and no actions for DELIVERED', async () => {
    mockAdmin();
    const awaitingOnline = {
      ...TEST_ADMIN_ORDER_DETAIL,
      status: 'AWAITING_PAYMENT' as const,
      paymentMethod: 'ONLINE' as const,
    };
    mockOrderDetail(awaitingOnline);
    const view = renderApp({
      initialEntry: `/admin/orders/${awaitingOnline.orderNumber}`,
    });
    expect(
      await screen.findByRole('button', { name: 'Cancel order' }),
    ).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Ship order' })).toBeNull();
    expect(
      screen.queryByRole('button', { name: 'Mark as delivered' }),
    ).toBeNull();
    view.unmount();

    mockOrderDetail({
      ...TEST_ADMIN_ORDER_DETAIL,
      status: 'DELIVERED',
      deliveredAt: '2026-12-30T08:30:00Z',
    });
    renderApp({
      initialEntry: `/admin/orders/${TEST_ADMIN_ORDER_DETAIL.orderNumber}`,
    });
    expect(
      await screen.findByText(/No further fulfilment actions are available/),
    ).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Ship order' })).toBeNull();
    expect(screen.queryByRole('button', { name: 'Cancel order' })).toBeNull();
    expect(
      screen.queryByRole('button', { name: 'Mark as delivered' }),
    ).toBeNull();
  });

  it('shows a not-found error for an unknown order', async () => {
    mockAdmin();
    server.use(
      http.get('*/api/v1/admin/orders/:orderNumber', () =>
        problemResponse({
          code: 'RESOURCE_NOT_FOUND',
          status: 404,
          title: 'Not found',
          detail: 'Order not found.',
        }),
      ),
    );
    renderApp({ initialEntry: '/admin/orders/CD-UNKNOWN-0001' });

    expect(
      await screen.findByText("We couldn't load this order."),
    ).toBeInTheDocument();
    expect(
      screen.getByText(/couldn.t find what you were looking for/),
    ).toBeInTheDocument();
    expect(
      screen.getByRole('link', { name: 'Back to order queue' }),
    ).toHaveAttribute('href', '/admin/orders');
  });
});

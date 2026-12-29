import { http, HttpResponse } from 'msw';
import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import { ADMIN_SESSION } from '../../../test/fixtures/auth';
import { pageOf } from '../../../test/fixtures/catalog';
import {
  TEST_ADMIN_ORDER_DETAIL,
  TEST_ADMIN_ORDER_SUMMARY,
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

describe('AdminOrderDetailPage', () => {
  it('shows read-only customer, items, payments, history and stock movements', async () => {
    mockAdmin();
    server.use(
      http.get('*/api/v1/admin/orders/:orderNumber', () =>
        HttpResponse.json(TEST_ADMIN_ORDER_DETAIL),
      ),
    );
    renderApp({
      initialEntry: `/admin/orders/${TEST_ADMIN_ORDER_DETAIL.orderNumber}`,
    });

    expect(
      await screen.findByRole('heading', {
        name: TEST_ADMIN_ORDER_DETAIL.orderNumber,
      }),
    ).toBeInTheDocument();
    expect(screen.getByText(/Read-only view\./)).toBeInTheDocument();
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
    expect(
      screen.getByRole('heading', { name: 'Status history' }),
    ).toBeInTheDocument();
    expect(
      screen.getByRole('heading', { name: 'Stock movements' }),
    ).toBeInTheDocument();
    expect(screen.getByText(/RESERVATION - variant #2001/)).toBeInTheDocument();
    expect(screen.getByText(/12 Temple Road/)).toBeInTheDocument();

    // Phase 3 admin view is read-only: no ship/deliver/cancel actions.
    expect(
      screen.queryByRole('button', { name: /ship|deliver|cancel/i }),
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

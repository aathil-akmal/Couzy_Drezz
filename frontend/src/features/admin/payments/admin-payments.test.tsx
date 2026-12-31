import { http, HttpResponse } from 'msw';
import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import { ADMIN_SESSION } from '../../../test/fixtures/auth';
import { pageOf } from '../../../test/fixtures/catalog';
import {
  TEST_ADMIN_PAYMENT_DETAIL,
  TEST_ADMIN_PAYMENT_DETAIL_PAID,
  TEST_ADMIN_PAYMENT_STUCK_SUMMARY,
  TEST_ADMIN_PAYMENT_SUMMARY,
  TEST_ADMIN_REFUND_DETAIL,
  TEST_FLAGGED_REFUND_DETAIL,
  TEST_FLAGGED_REFUND_SUMMARY,
  TEST_REFUND_SUMMARY,
} from '../../../test/fixtures/payments';
import { problemResponse } from '../../../test/mocks/handlers';
import { server } from '../../../test/mocks/server';
import { renderApp } from '../../../test/renderApp';

function mockAdmin() {
  server.use(
    http.post('*/api/v1/auth/refresh', () => HttpResponse.json(ADMIN_SESSION)),
  );
}

describe('AdminPaymentsPage', () => {
  it('lists payments with stuck/refund-pending badges and applies all filters', async () => {
    const user = userEvent.setup();
    mockAdmin();
    const requests: URLSearchParams[] = [];
    server.use(
      http.get('*/api/v1/admin/payments', ({ request }) => {
        requests.push(new URL(request.url).searchParams);
        return HttpResponse.json(
          pageOf(
            [TEST_ADMIN_PAYMENT_SUMMARY, TEST_ADMIN_PAYMENT_STUCK_SUMMARY],
            { page: 1, pageSize: 20 },
          ),
        );
      }),
    );
    renderApp({ initialEntry: '/admin/payments' });

    expect(
      await screen.findByRole('heading', { name: 'Payment monitoring' }),
    ).toBeInTheDocument();
    const table = await screen.findByRole('table');
    expect(
      within(table).getByRole('link', { name: 'View payment #502' }),
    ).toHaveAttribute('href', '/admin/payments/502');
    const orderNumber = TEST_ADMIN_PAYMENT_SUMMARY.orderNumber ?? '';
    expect(
      within(table).getAllByRole('link', { name: orderNumber })[0],
    ).toHaveAttribute(
      'href',
      `/admin/orders/${encodeURIComponent(orderNumber)}`,
    );
    // Each REFUND_PENDING row shows both the status pill and the flag badge.
    expect(
      within(table).getAllByText('Refund pending').length,
    ).toBeGreaterThanOrEqual(2);
    expect(within(table).getByText('Stuck')).toBeInTheDocument();

    expect(requests[0]?.get('page')).toBe('1');
    expect(requests[0]?.get('pageSize')).toBe('20');
    expect(requests[0]?.has('stuck')).toBe(false);
    expect(requests[0]?.has('refundPending')).toBe(false);

    await user.type(screen.getByLabelText('Search'), 'FAKE-7A1C');
    await user.selectOptions(screen.getByLabelText('Status'), 'REFUND_PENDING');
    await user.type(screen.getByLabelText('Provider'), 'FAKE');
    await user.type(screen.getByLabelText('Created from'), '2026-12-01');
    await user.type(screen.getByLabelText('Created to'), '2026-12-31');
    await user.click(screen.getByLabelText('Stuck only'));
    await user.click(screen.getByLabelText('Refund pending only'));
    await user.click(screen.getByRole('button', { name: 'Apply filters' }));

    await waitFor(() => {
      expect(requests).toHaveLength(2);
    });
    const applied = requests[1];
    expect(applied?.get('q')).toBe('FAKE-7A1C');
    expect(applied?.get('status')).toBe('REFUND_PENDING');
    expect(applied?.get('provider')).toBe('FAKE');
    expect(applied?.get('from')).toBe('2026-12-01');
    expect(applied?.get('to')).toBe('2026-12-31');
    expect(applied?.get('stuck')).toBe('true');
    expect(applied?.get('refundPending')).toBe('true');
    expect(applied?.get('page')).toBe('1');

    await user.click(screen.getByRole('button', { name: 'Clear filters' }));
    await waitFor(() => {
      expect(requests).toHaveLength(3);
    });
    expect(requests[2]?.has('q')).toBe(false);
    expect(requests[2]?.has('stuck')).toBe(false);
  });

  it('shows an empty state and an error state with retry', async () => {
    mockAdmin();
    server.use(
      http.get('*/api/v1/admin/payments', () =>
        HttpResponse.json(pageOf([], { page: 1, pageSize: 20 })),
      ),
    );
    const view = renderApp({ initialEntry: '/admin/payments' });
    expect(
      await screen.findByText('No payments match these filters'),
    ).toBeInTheDocument();
    view.unmount();

    server.use(
      http.get('*/api/v1/admin/payments', () =>
        problemResponse({
          code: 'INTERNAL_ERROR',
          status: 500,
          title: 'Internal error',
          detail: 'Could not load payments.',
        }),
      ),
    );
    renderApp({ initialEntry: '/admin/payments' });
    expect(
      await screen.findByText("We couldn't load payments."),
    ).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Try again' })).toBeEnabled();
  });
});

describe('AdminPaymentDetailPage', () => {
  it('shows payment summary, linked order, attempts, event timeline and refunds', async () => {
    mockAdmin();
    server.use(
      http.get('*/api/v1/admin/payments/:id', () =>
        HttpResponse.json(TEST_ADMIN_PAYMENT_DETAIL),
      ),
    );
    renderApp({ initialEntry: '/admin/payments/502' });

    expect(
      await screen.findByRole('heading', { name: 'Payment #502' }),
    ).toBeInTheDocument();
    expect(screen.getAllByText('Refund pending').length).toBeGreaterThan(0);
    expect(
      screen.getByRole('heading', { name: 'Linked order' }),
    ).toBeInTheDocument();
    expect(
      screen.getByRole('link', {
        name: TEST_ADMIN_PAYMENT_DETAIL.order?.orderNumber,
      }),
    ).toHaveAttribute(
      'href',
      `/admin/orders/${encodeURIComponent(
        TEST_ADMIN_PAYMENT_DETAIL.order?.orderNumber ?? '',
      )}`,
    );
    expect(
      screen.getByRole('heading', { name: 'Order payment attempts' }),
    ).toBeInTheDocument();
    expect(
      screen.getByRole('heading', { name: 'Webhook events' }),
    ).toBeInTheDocument();
    expect(screen.getByText('payment.completed')).toBeInTheDocument();
    expect(screen.getByText('PROCESSED')).toBeInTheDocument();
    expect(screen.getByText('Signature verified')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Refund #801' })).toHaveAttribute(
      'href',
      '/admin/refunds/801',
    );
    // REFUND_PENDING payments cannot start another refund.
    expect(screen.queryByRole('button', { name: 'Refund payment' })).toBeNull();
  });

  it('reuses the same Idempotency-Key when retrying a failed refund and rotates it on reopen', async () => {
    const user = userEvent.setup();
    mockAdmin();
    server.use(
      http.get('*/api/v1/admin/payments/:id', () =>
        HttpResponse.json(TEST_ADMIN_PAYMENT_DETAIL_PAID),
      ),
    );
    const keys: (string | null)[] = [];
    const bodies: Record<string, unknown>[] = [];
    let attempt = 0;
    server.use(
      http.post('*/api/v1/admin/payments/:id/refunds', async ({ request }) => {
        attempt += 1;
        keys.push(request.headers.get('idempotency-key'));
        bodies.push((await request.json()) as Record<string, unknown>);
        if (attempt === 1) {
          return problemResponse({
            code: 'PAYMENT_PROVIDER_ERROR',
            status: 502,
            title: 'Payment provider error',
            detail: 'The fake gateway is temporarily unavailable.',
          });
        }
        return HttpResponse.json(TEST_REFUND_SUMMARY, { status: 202 });
      }),
    );
    renderApp({ initialEntry: '/admin/payments/502' });

    await user.click(
      await screen.findByRole('button', { name: 'Refund payment' }),
    );
    let dialog = screen.getByRole('dialog', { name: 'Refund payment #502' });
    await user.click(
      within(dialog).getByRole('button', { name: 'Request refund' }),
    );
    expect(within(dialog).getByText('Reason is required.')).toBeInTheDocument();

    await user.type(
      within(dialog).getByLabelText('Reason'),
      'Customer requested cancellation',
    );
    await user.type(
      within(dialog).getByLabelText('Note (optional)'),
      'Checked order',
    );
    await user.click(
      within(dialog).getByRole('button', { name: 'Request refund' }),
    );

    expect(
      await within(dialog).findByText(
        'The payment provider could not start your payment. Please try again.',
      ),
    ).toBeInTheDocument();
    expect(keys).toHaveLength(1);
    expect(keys[0]).toBeTruthy();
    expect(bodies[0]).toEqual({
      reason: 'Customer requested cancellation',
      note: 'Checked order',
    });

    // Retry while the dialog stays open: same key, no duplicate refund.
    await user.click(
      within(dialog).getByRole('button', { name: 'Request refund' }),
    );
    expect(
      await screen.findByText(/requested - current status: Processing/),
    ).toBeInTheDocument();
    expect(keys).toHaveLength(2);
    expect(keys[1]).toBe(keys[0]);
    expect(screen.getByRole('link', { name: '#801' })).toHaveAttribute(
      'href',
      '/admin/refunds/801',
    );
    expect(screen.queryByRole('dialog')).toBeNull();

    // Reopening the dialog generates a fresh key for a new refund request.
    await user.click(screen.getByRole('button', { name: 'Refund payment' }));
    dialog = screen.getByRole('dialog', { name: 'Refund payment #502' });
    await user.type(within(dialog).getByLabelText('Reason'), 'Second request');
    await user.click(
      within(dialog).getByRole('button', { name: 'Request refund' }),
    );
    await waitFor(() => {
      expect(keys).toHaveLength(3);
    });
    expect(keys[2]).toBeTruthy();
    expect(keys[2]).not.toBe(keys[0]);
  });

  it('requires an offline note when recording a COD refund', async () => {
    const user = userEvent.setup();
    mockAdmin();
    server.use(
      http.get('*/api/v1/admin/payments/:id', () =>
        HttpResponse.json({
          ...TEST_ADMIN_PAYMENT_DETAIL_PAID,
          provider: 'COD',
          methodDetail: 'CASH_ON_DELIVERY',
          providerReference: 'COD-502',
          order: {
            ...TEST_ADMIN_PAYMENT_DETAIL_PAID.order,
            paymentMethod: 'COD',
          },
        }),
      ),
    );
    let body: Record<string, unknown> | null = null;
    server.use(
      http.post('*/api/v1/admin/payments/:id/refunds', async ({ request }) => {
        body = (await request.json()) as Record<string, unknown>;
        return HttpResponse.json(
          {
            ...TEST_REFUND_SUMMARY,
            mode: 'MANUAL',
            status: 'COMPLETED',
            origin: 'ADMIN',
            note: 'Cash returned at counter',
          },
          { status: 202 },
        );
      }),
    );
    renderApp({ initialEntry: '/admin/payments/502' });

    await user.click(
      await screen.findByRole('button', { name: 'Refund payment' }),
    );
    const dialog = screen.getByRole('dialog', { name: 'Refund payment #502' });
    await user.type(within(dialog).getByLabelText('Reason'), 'Goodwill refund');
    await user.click(
      within(dialog).getByRole('button', { name: 'Request refund' }),
    );
    expect(
      within(dialog).getByText(
        'A note is required when recording a cash-on-delivery refund offline.',
      ),
    ).toBeInTheDocument();
    expect(body).toBeNull();

    await user.type(
      within(dialog).getByLabelText('Offline refund note'),
      'Cash returned at counter',
    );
    await user.click(
      within(dialog).getByRole('button', { name: 'Request refund' }),
    );
    expect(
      await screen.findByText(/current status: Completed/),
    ).toBeInTheDocument();
    expect(body).toEqual({
      reason: 'Goodwill refund',
      note: 'Cash returned at counter',
    });
  });
});

describe('AdminRefundsPage', () => {
  it('lists refunds with flags and applies status/mode/date filters', async () => {
    const user = userEvent.setup();
    mockAdmin();
    const requests: URLSearchParams[] = [];
    server.use(
      http.get('*/api/v1/admin/refunds', ({ request }) => {
        requests.push(new URL(request.url).searchParams);
        return HttpResponse.json(
          pageOf([TEST_REFUND_SUMMARY, TEST_FLAGGED_REFUND_SUMMARY], {
            page: 1,
            pageSize: 20,
          }),
        );
      }),
    );
    renderApp({ initialEntry: '/admin/refunds' });

    expect(
      await screen.findByRole('heading', { name: 'Refund records' }),
    ).toBeInTheDocument();
    const table = await screen.findByRole('table');
    expect(
      within(table).getByRole('link', { name: 'View refund #801' }),
    ).toHaveAttribute('href', '/admin/refunds/801');
    expect(
      within(table).getByRole('link', { name: 'View refund #802' }),
    ).toHaveAttribute('href', '/admin/refunds/802');
    expect(within(table).getByText('Flagged')).toBeInTheDocument();
    expect(within(table).getAllByText('Customer').length).toBe(2);

    await user.selectOptions(screen.getByLabelText('Status'), 'PROCESSING');
    await user.selectOptions(screen.getByLabelText('Mode'), 'API');
    await user.type(screen.getByLabelText('Created from'), '2026-12-01');
    await user.type(screen.getByLabelText('Created to'), '2026-12-31');
    await user.click(screen.getByRole('button', { name: 'Apply filters' }));

    await waitFor(() => {
      expect(requests).toHaveLength(2);
    });
    expect(requests[1]?.get('status')).toBe('PROCESSING');
    expect(requests[1]?.get('mode')).toBe('API');
    expect(requests[1]?.get('from')).toBe('2026-12-01');
    expect(requests[1]?.get('to')).toBe('2026-12-31');
  });
});

describe('AdminRefundDetailPage', () => {
  it('shows details, flags and history, and confirms a flagged refund with a note', async () => {
    const user = userEvent.setup();
    mockAdmin();
    let current = TEST_FLAGGED_REFUND_DETAIL;
    server.use(
      http.get('*/api/v1/admin/refunds/:id', () => HttpResponse.json(current)),
      http.post('*/api/v1/admin/refunds/:id/confirm', async ({ request }) => {
        const body = (await request.json()) as Record<string, unknown>;
        current = {
          ...current,
          refund: {
            ...current.refund,
            status: 'COMPLETED',
            providerStatus: 'CONFIRMED',
            note: String(body['note'] ?? ''),
            confirmedAt: '2026-12-29T08:00:00Z',
          },
        };
        return HttpResponse.json(current.refund);
      }),
    );
    renderApp({ initialEntry: '/admin/refunds/802' });

    expect(
      await screen.findByRole('heading', { name: 'Refund #802' }),
    ).toBeInTheDocument();
    expect(screen.getAllByText('Flagged').length).toBeGreaterThan(0);
    expect(screen.getByText('TIMEOUT')).toBeInTheDocument();
    expect(
      screen.getByText(/Confirm only after checking the gateway or bank/),
    ).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Payment #502' })).toHaveAttribute(
      'href',
      '/admin/payments/502',
    );
    expect(
      screen.getByRole('link', {
        name: TEST_ADMIN_REFUND_DETAIL.order?.orderNumber,
      }),
    ).toBeInTheDocument();
    expect(screen.getByText('REFUND_TIMEOUT')).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Confirm refund' }));
    const dialog = screen.getByRole('dialog', { name: 'Confirm refund' });
    await user.type(
      within(dialog).getByLabelText('Note (optional)'),
      'Checked with bank',
    );
    await user.click(
      within(dialog).getByRole('button', { name: 'Confirm refund' }),
    );

    expect(
      await screen.findByText(
        'Refund #802 confirmed. Payment marked as refunded.',
      ),
    ).toBeInTheDocument();
    expect(screen.queryByRole('dialog')).toBeNull();
    await waitFor(() => {
      expect(
        screen.getByText('Completed', { selector: 'span' }),
      ).toBeInTheDocument();
    });
    expect(screen.queryByRole('button', { name: 'Confirm refund' })).toBeNull();
  });

  it('cancels a REQUESTED refund and returns the payment to PAID', async () => {
    const user = userEvent.setup();
    mockAdmin();
    let current = {
      ...TEST_ADMIN_REFUND_DETAIL,
      refund: {
        ...TEST_REFUND_SUMMARY,
        status: 'REQUESTED',
        providerReference: null,
        providerStatus: null,
      },
      payment: {
        ...TEST_ADMIN_REFUND_DETAIL.payment,
        status: 'PAID',
      },
    };
    let cancelBody: Record<string, unknown> | null = null;
    server.use(
      http.get('*/api/v1/admin/refunds/:id', () => HttpResponse.json(current)),
      http.post('*/api/v1/admin/refunds/:id/cancel', async ({ request }) => {
        cancelBody = (await request.json()) as Record<string, unknown>;
        current = {
          ...current,
          refund: { ...current.refund, status: 'CANCELLED' },
        };
        return HttpResponse.json(current.refund);
      }),
    );
    renderApp({ initialEntry: '/admin/refunds/801' });

    await user.click(
      await screen.findByRole('button', { name: 'Cancel refund' }),
    );
    const dialog = screen.getByRole('dialog', { name: 'Cancel refund' });
    await user.click(
      within(dialog).getByRole('button', { name: 'Confirm cancellation' }),
    );

    expect(
      await screen.findByText(
        'Refund #801 cancelled. The payment is PAID again.',
      ),
    ).toBeInTheDocument();
    expect(cancelBody).toEqual({});
    expect(screen.queryByRole('button', { name: 'Cancel refund' })).toBeNull();
  });

  it('shows a server error inline when confirmation fails', async () => {
    const user = userEvent.setup();
    mockAdmin();
    server.use(
      http.get('*/api/v1/admin/refunds/:id', () =>
        HttpResponse.json(TEST_ADMIN_REFUND_DETAIL),
      ),
      http.post('*/api/v1/admin/refunds/:id/confirm', () =>
        problemResponse({
          code: 'INVALID_STATE_TRANSITION',
          status: 409,
          title: 'Invalid state transition',
          detail: 'This refund has already been confirmed.',
        }),
      ),
    );
    renderApp({ initialEntry: '/admin/refunds/801' });

    await user.click(
      await screen.findByRole('button', { name: 'Confirm refund' }),
    );
    const dialog = screen.getByRole('dialog', { name: 'Confirm refund' });
    await user.click(
      within(dialog).getByRole('button', { name: 'Confirm refund' }),
    );
    expect(
      await within(dialog).findByText(
        'This refund has already been confirmed.',
      ),
    ).toBeInTheDocument();
    expect(
      screen.getByRole('dialog', { name: 'Confirm refund' }),
    ).toBeInTheDocument();
  });
});

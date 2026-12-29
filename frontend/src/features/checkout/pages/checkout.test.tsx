import { http, HttpResponse } from 'msw';
import { act, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import { queryKeys } from '../../../lib/queryKeys';
import { CUSTOMER_SESSION } from '../../../test/fixtures/auth';
import {
  ONLINE_ORDER_NUMBER,
  ONLINE_PAYMENT_REFERENCE,
  TEST_CART_INSUFFICIENT,
  TEST_CART_ITEM,
  TEST_CART_LOW_STOCK,
  TEST_CART_ONE,
  TEST_COD_ORDER,
  TEST_ONLINE_ORDER_AWAITING,
  TEST_ONLINE_ORDER_FAILED,
  TEST_ONLINE_ORDER_PROCESSING,
  TEST_PREVIEW_BLOCKED,
  TEST_PREVIEW_INSUFFICIENT,
  TEST_PREVIEW_LOW_STOCK,
  TEST_PREVIEW_LOW_STOCK_WARNING,
  TEST_PREVIEW_ONE,
} from '../../../test/fixtures/orders';
import { problemResponse } from '../../../test/mocks/handlers';
import { server } from '../../../test/mocks/server';
import { renderApp } from '../../../test/renderApp';

function mockCheckoutBasics() {
  server.use(
    http.post('*/api/v1/auth/refresh', () =>
      HttpResponse.json(CUSTOMER_SESSION),
    ),
    http.get('*/api/v1/cart', () => HttpResponse.json(TEST_CART_ONE)),
    http.post('*/api/v1/checkout/preview', () =>
      HttpResponse.json(TEST_PREVIEW_ONE),
    ),
  );
}

describe('CheckoutPage', () => {
  it('shows server-priced totals and reuses the same Idempotency-Key when retrying the same payload', async () => {
    const user = userEvent.setup();
    mockCheckoutBasics();
    const placements: { key: string | null; body: Record<string, unknown> }[] =
      [];
    server.use(
      http.post('*/api/v1/account/orders', async ({ request }) => {
        placements.push({
          key: request.headers.get('idempotency-key'),
          body: (await request.json()) as Record<string, unknown>,
        });
        if (placements.length === 1) {
          return problemResponse({
            code: 'PAYMENT_PROVIDER_ERROR',
            status: 502,
            title: 'Payment provider error',
            detail: 'The payment provider is unavailable.',
          });
        }
        return HttpResponse.json(TEST_COD_ORDER, { status: 201 });
      }),
      http.get('*/api/v1/account/orders/:orderNumber', () =>
        HttpResponse.json(TEST_COD_ORDER),
      ),
    );
    renderApp({ initialEntry: '/checkout' });

    expect(
      await screen.findByRole('heading', { name: 'Checkout' }),
    ).toBeInTheDocument();
    expect(await screen.findByText('Flat shipping')).toBeInTheDocument();
    expect(screen.getAllByText('LKR 350.00').length).toBeGreaterThan(0);
    expect(screen.getAllByText('LKR 6,850.00').length).toBeGreaterThan(0);
    expect(screen.getByText(/12 Temple Road/)).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Place order' }));
    expect(
      await screen.findByText(
        'The payment provider could not start your payment. Please try again.',
      ),
    ).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Place order' }));

    expect(
      await screen.findByText(
        /thank you! your order is confirmed and being prepared/i,
      ),
    ).toBeInTheDocument();
    expect(placements).toHaveLength(2);
    expect(placements[0]?.key).toBeTruthy();
    expect(placements[1]?.key).toBe(placements[0]?.key);
    expect(placements[0]?.body).toEqual({
      shippingAddressId: 101,
      billingAddressId: null,
      paymentMethod: 'COD',
    });
  });

  it('generates a new Idempotency-Key when the cart changes after a failed attempt', async () => {
    const user = userEvent.setup();
    mockCheckoutBasics();
    const keys: (string | null)[] = [];
    server.use(
      http.post('*/api/v1/account/orders', ({ request }) => {
        keys.push(request.headers.get('idempotency-key'));
        if (keys.length === 1) {
          return problemResponse({
            code: 'PAYMENT_PROVIDER_ERROR',
            status: 502,
            title: 'Payment provider error',
          });
        }
        return HttpResponse.json(TEST_COD_ORDER, { status: 201 });
      }),
      http.get('*/api/v1/account/orders/:orderNumber', () =>
        HttpResponse.json(TEST_COD_ORDER),
      ),
    );
    const { queryClient } = renderApp({ initialEntry: '/checkout' });

    await screen.findByText('Flat shipping');
    await user.click(screen.getByRole('button', { name: 'Place order' }));
    await screen.findByText(
      'The payment provider could not start your payment. Please try again.',
    );

    act(() => {
      queryClient.setQueryData(queryKeys.cart, {
        ...TEST_CART_ONE,
        items: [
          {
            ...TEST_CART_ITEM,
            quantity: 2,
            lineTotal: '13000.00',
          },
        ],
        subtotal: '13000.00',
        totalQuantity: 2,
      });
    });
    await user.click(screen.getByRole('button', { name: 'Place order' }));

    await waitFor(() => {
      expect(keys).toHaveLength(2);
    });
    expect(keys[0]).toBeTruthy();
    expect(keys[1]).toBeTruthy();
    expect(keys[1]).not.toBe(keys[0]);
  });

  it('places an online order, redirects to the fake gateway and confirms payment through the result page', async () => {
    const user = userEvent.setup();
    mockCheckoutBasics();
    let paid = false;
    let placedBody: Record<string, unknown> | null = null;
    let placedKey: string | null = null;
    let simulatedBody: Record<string, unknown> | null = null;
    server.use(
      http.post('*/api/v1/account/orders', async ({ request }) => {
        placedBody = (await request.json()) as Record<string, unknown>;
        placedKey = request.headers.get('idempotency-key');
        return HttpResponse.json(TEST_ONLINE_ORDER_AWAITING, { status: 201 });
      }),
      http.get('*/api/v1/account/orders/:orderNumber', () =>
        HttpResponse.json(
          paid ? TEST_ONLINE_ORDER_PROCESSING : TEST_ONLINE_ORDER_AWAITING,
        ),
      ),
      http.post(
        '*/api/v1/fake-gateway/checkout/:paymentReference/simulate',
        async ({ request }) => {
          simulatedBody = (await request.json()) as Record<string, unknown>;
          paid = true;
          return HttpResponse.json({
            orderNumber: ONLINE_ORDER_NUMBER,
            outcome: 'SUCCESS',
            orderStatus: 'PROCESSING',
          });
        },
      ),
    );
    const { router } = renderApp({ initialEntry: '/checkout' });

    await screen.findByText('Flat shipping');
    await user.click(
      screen.getByRole('radio', { name: /online card payment/i }),
    );
    await user.click(
      screen.getByRole('button', { name: 'Continue to payment' }),
    );

    expect(
      await screen.findByRole('heading', { name: 'Fake payment gateway' }),
    ).toBeInTheDocument();
    expect(
      await screen.findByText(`Payment for ${ONLINE_ORDER_NUMBER}`),
    ).toBeInTheDocument();
    expect(placedBody).toEqual({
      shippingAddressId: 101,
      billingAddressId: null,
      paymentMethod: 'ONLINE',
    });
    expect(placedKey).toBeTruthy();

    await user.click(
      screen.getByRole('button', { name: 'Simulate successful payment' }),
    );

    expect(
      await screen.findByRole('heading', { name: 'Payment confirmed' }),
    ).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/checkout/result');
    expect(router.state.location.search).toBe(
      `?order=${encodeURIComponent(ONLINE_ORDER_NUMBER)}`,
    );
    expect(simulatedBody).toEqual({ outcome: 'SUCCESS' });
  });

  it('renders the not-found page for /fake-gateway when the provider is not fake', async () => {
    let simulateCalls = 0;
    server.use(
      http.post('*/api/v1/auth/refresh', () =>
        HttpResponse.json(CUSTOMER_SESSION),
      ),
      http.get('*/api/v1/payments/config', () =>
        HttpResponse.json({ fakeGatewayEnabled: false }),
      ),
      http.post(
        '*/api/v1/fake-gateway/checkout/:paymentReference/simulate',
        () => {
          simulateCalls += 1;
          return HttpResponse.json({ orderNumber: ONLINE_ORDER_NUMBER });
        },
      ),
    );
    renderApp({
      initialEntry: `/fake-gateway?order=${ONLINE_ORDER_NUMBER}&payment=${ONLINE_PAYMENT_REFERENCE}`,
    });

    expect(await screen.findByText('404')).toBeInTheDocument();
    expect(
      screen.queryByRole('heading', { name: 'Fake payment gateway' }),
    ).not.toBeInTheDocument();
    expect(
      screen.queryByRole('button', { name: 'Simulate successful payment' }),
    ).not.toBeInTheDocument();
    expect(simulateCalls).toBe(0);
  });

  it('shows a failed gateway payment with a retry link to the order', async () => {
    const user = userEvent.setup();
    mockCheckoutBasics();
    server.use(
      http.get('*/api/v1/account/orders/:orderNumber', () =>
        HttpResponse.json(TEST_ONLINE_ORDER_FAILED),
      ),
      http.post(
        '*/api/v1/fake-gateway/checkout/:paymentReference/simulate',
        () =>
          HttpResponse.json({
            orderNumber: ONLINE_ORDER_NUMBER,
            outcome: 'FAILED',
            orderStatus: 'AWAITING_PAYMENT',
          }),
      ),
    );
    renderApp({
      initialEntry: `/fake-gateway?order=${ONLINE_ORDER_NUMBER}&payment=${ONLINE_PAYMENT_REFERENCE}`,
    });

    await user.click(
      await screen.findByRole('button', { name: 'Simulate declined payment' }),
    );

    expect(
      await screen.findByRole('heading', { name: 'Payment not completed' }),
    ).toBeInTheDocument();
    expect(screen.getByText(/payment declined/i)).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Retry payment' })).toHaveAttribute(
      'href',
      `/account/orders/${encodeURIComponent(ONLINE_ORDER_NUMBER)}`,
    );
  });

  it('polls the confirming-payment state until the order becomes PROCESSING', async () => {
    mockCheckoutBasics();
    let polls = 0;
    server.use(
      http.get('*/api/v1/account/orders/:orderNumber', () => {
        polls += 1;
        return HttpResponse.json(
          polls === 1
            ? TEST_ONLINE_ORDER_AWAITING
            : TEST_ONLINE_ORDER_PROCESSING,
        );
      }),
    );
    renderApp({
      initialEntry: `/checkout/result?order=${ONLINE_ORDER_NUMBER}`,
    });

    expect(
      await screen.findByRole('heading', { name: 'Confirming payment' }),
    ).toBeInTheDocument();
    expect(screen.getByText(/updates automatically/i)).toBeInTheDocument();

    expect(
      await screen.findByRole(
        'heading',
        { name: 'Payment confirmed' },
        { timeout: 4000 },
      ),
    ).toBeInTheDocument();
    expect(polls).toBeGreaterThanOrEqual(2);
  });

  it('blocks placement when the preview has warnings and links back to the bag', async () => {
    server.use(
      http.post('*/api/v1/auth/refresh', () =>
        HttpResponse.json(CUSTOMER_SESSION),
      ),
      http.get('*/api/v1/cart', () => HttpResponse.json(TEST_CART_ONE)),
      http.post('*/api/v1/checkout/preview', () =>
        HttpResponse.json(TEST_PREVIEW_BLOCKED),
      ),
    );
    renderApp({ initialEntry: '/checkout' });

    expect(
      await screen.findByText(/is unavailable\. Remove it from your bag/i),
    ).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Place order' })).toBeDisabled();
    expect(
      screen.getByRole('link', { name: 'Review your bag' }),
    ).toHaveAttribute('href', '/cart');
  });

  it('treats low-stock lines as informational and keeps Place order and Continue to payment enabled', async () => {
    const user = userEvent.setup();
    server.use(
      http.post('*/api/v1/auth/refresh', () =>
        HttpResponse.json(CUSTOMER_SESSION),
      ),
      http.get('*/api/v1/cart', () => HttpResponse.json(TEST_CART_LOW_STOCK)),
      http.post('*/api/v1/checkout/preview', () =>
        HttpResponse.json(TEST_PREVIEW_LOW_STOCK),
      ),
    );
    renderApp({ initialEntry: '/checkout' });

    expect(
      await screen.findByText('Only 5 left in stock.'),
    ).toBeInTheDocument();
    expect(screen.queryByRole('link', { name: 'Review your bag' })).toBeNull();
    expect(screen.queryByRole('alert')).toBeNull();
    expect(screen.getByRole('button', { name: 'Place order' })).toBeEnabled();

    await user.click(
      screen.getByRole('radio', { name: /online card payment/i }),
    );
    expect(
      screen.getByRole('button', { name: 'Continue to payment' }),
    ).toBeEnabled();
  });

  it('renders a low-stock warning as an info note rather than a blocking error', async () => {
    server.use(
      http.post('*/api/v1/auth/refresh', () =>
        HttpResponse.json(CUSTOMER_SESSION),
      ),
      http.get('*/api/v1/cart', () => HttpResponse.json(TEST_CART_LOW_STOCK)),
      http.post('*/api/v1/checkout/preview', () =>
        HttpResponse.json(TEST_PREVIEW_LOW_STOCK_WARNING),
      ),
    );
    renderApp({ initialEntry: '/checkout' });

    const warning = await screen.findByText(
      'Only 5 left of Linen Wrap Dress (Blush / S).',
    );
    expect(warning.closest('[role="status"]')).not.toBeNull();
    expect(screen.queryByRole('link', { name: 'Review your bag' })).toBeNull();
    expect(screen.queryByRole('alert')).toBeNull();
    expect(screen.getByRole('button', { name: 'Place order' })).toBeEnabled();
  });

  it('blocks placement and online payment when a preview line has insufficient stock', async () => {
    const user = userEvent.setup();
    server.use(
      http.post('*/api/v1/auth/refresh', () =>
        HttpResponse.json(CUSTOMER_SESSION),
      ),
      http.get('*/api/v1/cart', () =>
        HttpResponse.json(TEST_CART_INSUFFICIENT),
      ),
      http.post('*/api/v1/checkout/preview', () =>
        HttpResponse.json(TEST_PREVIEW_INSUFFICIENT),
      ),
    );
    renderApp({ initialEntry: '/checkout' });

    expect(
      await screen.findByText(
        /Only 1 units of Linen Wrap Dress \(Blush \/ M\) are available\./i,
      ),
    ).toBeInTheDocument();
    expect(
      screen.getByText('Only 1 available - update it in your bag.'),
    ).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Place order' })).toBeDisabled();
    expect(
      screen.getByRole('link', { name: 'Review your bag' }),
    ).toHaveAttribute('href', '/cart');

    await user.click(
      screen.getByRole('radio', { name: /online card payment/i }),
    );
    expect(
      screen.getByRole('button', { name: 'Continue to payment' }),
    ).toBeDisabled();
  });

  it('asks for a shipping address when the address book is empty', async () => {
    server.use(
      http.post('*/api/v1/auth/refresh', () =>
        HttpResponse.json(CUSTOMER_SESSION),
      ),
      http.get('*/api/v1/account/addresses', () => HttpResponse.json([])),
      http.get('*/api/v1/cart', () => HttpResponse.json(TEST_CART_ONE)),
    );
    renderApp({ initialEntry: '/checkout' });

    expect(
      await screen.findByText('Add a shipping address first'),
    ).toBeInTheDocument();
    expect(
      screen.getByRole('link', { name: 'Add an address' }),
    ).toHaveAttribute('href', '/account/addresses');
  });
});

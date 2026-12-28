import { http, HttpResponse } from 'msw';
import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import { pageOf, TEST_PRODUCT_CARDS } from '../../../test/fixtures/catalog';
import { CUSTOMER_SESSION } from '../../../test/fixtures/auth';
import { TEST_CART_EMPTY, TEST_CART_ONE } from '../../../test/fixtures/orders';
import { problemResponse } from '../../../test/mocks/handlers';
import { server } from '../../../test/mocks/server';
import { renderApp } from '../../../test/renderApp';

describe('Catalog listing URL-driven filters', () => {
  it('reads colour from the URL, requests it, and writes size changes back to the URL', async () => {
    const productRequests: URL[] = [];
    server.use(
      http.get('*/api/v1/products', ({ request }) => {
        productRequests.push(new URL(request.url));
        return HttpResponse.json(pageOf(TEST_PRODUCT_CARDS.slice(0, 1)));
      }),
    );

    const user = userEvent.setup();
    const { router } = renderApp({
      initialEntry: '/shop?color=blush&sort=price_asc',
    });

    expect(
      await screen.findByRole('heading', { name: 'Shop all pieces' }),
    ).toBeInTheDocument();

    await waitFor(() => {
      expect(productRequests.length).toBeGreaterThan(0);
    });
    expect(productRequests.at(-1)?.searchParams.get('color')).toBe('blush');
    expect(productRequests.at(-1)?.searchParams.get('sort')).toBe('price_asc');

    const blushFilter = await screen.findByRole('button', { name: 'Blush' });
    expect(blushFilter).toHaveAttribute('aria-pressed', 'true');

    await user.click(screen.getByRole('button', { name: 'M' }));

    await waitFor(() => {
      expect(router.state.location.search).toContain('size=M');
    });
    await waitFor(() => {
      expect(productRequests.at(-1)?.searchParams.get('size')).toBe('M');
    });
    expect(productRequests.at(-1)?.searchParams.get('color')).toBe('blush');
    expect(productRequests.at(-1)?.searchParams.get('sort')).toBe('price_asc');
    expect(router.state.location.search).not.toContain('page=');
  });

  it('opens the mobile filter drawer and applies a colour filter', async () => {
    const user = userEvent.setup();
    const { router } = renderApp({ initialEntry: '/shop' });

    await screen.findByRole('heading', { name: 'Shop all pieces' });
    await user.click(screen.getByRole('button', { name: 'Filters' }));

    const dialog = await screen.findByRole('dialog', { name: 'Filters' });
    await user.click(within(dialog).getByRole('button', { name: 'Sage' }));

    expect(router.state.location.search).toContain('color=sage');

    await user.click(
      within(dialog).getByRole('button', { name: 'Show results' }),
    );
    expect(screen.queryByRole('dialog', { name: 'Filters' })).toBeNull();
  });

  it('sends the search term and shows a search heading', async () => {
    const productRequests: URL[] = [];
    server.use(
      http.get('*/api/v1/products', ({ request }) => {
        productRequests.push(new URL(request.url));
        return HttpResponse.json(pageOf(TEST_PRODUCT_CARDS.slice(0, 1)));
      }),
    );
    renderApp({ initialEntry: '/shop?q=linen%20dress' });

    expect(
      await screen.findByRole('heading', {
        name: 'Search results for “linen dress”',
      }),
    ).toBeInTheDocument();
    await waitFor(() => {
      expect(productRequests.at(-1)?.searchParams.get('q')).toBe('linen dress');
    });
  });

  it('shows breadcrumbs and subcategories on a category page', async () => {
    renderApp({ initialEntry: '/category/women' });

    expect(
      await screen.findByRole('heading', { name: 'Women' }),
    ).toBeInTheDocument();
    const breadcrumb = await screen.findByRole('navigation', {
      name: 'Breadcrumb',
    });
    expect(within(breadcrumb).getByText('Home')).toBeInTheDocument();
    expect(
      await screen.findByRole('link', { name: 'Dresses' }),
    ).toHaveAttribute('href', '/category/dresses');
  });

  it('shows a friendly not-found state for an unknown or inactive category', async () => {
    renderApp({ initialEntry: '/category/retired-department' });

    expect(
      await screen.findByText(/we couldn.t find that department/i),
    ).toBeInTheDocument();
    expect(
      screen.getByRole('link', { name: /browse all pieces/i }),
    ).toHaveAttribute('href', '/shop');
  });

  it('retries after a product list failure', async () => {
    let attempts = 0;
    server.use(
      http.get('*/api/v1/products', () => {
        attempts += 1;
        if (attempts === 1) {
          return problemResponse({
            code: 'INTERNAL_ERROR',
            status: 500,
            title: 'Internal error',
          });
        }
        return HttpResponse.json(pageOf(TEST_PRODUCT_CARDS.slice(0, 1)));
      }),
    );

    const user = userEvent.setup();
    renderApp({ initialEntry: '/shop' });

    expect(
      await screen.findByText(/we couldn.t load pieces just now/i),
    ).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: /try again/i }));

    expect(
      await screen.findByRole('heading', { name: 'Linen Wrap Dress' }),
    ).toBeInTheDocument();
  });
});

describe('Product detail page', () => {
  it('disables unavailable sizes, shows low-stock availability and enables add-to-bag once a size is selected', async () => {
    const user = userEvent.setup();
    renderApp({ initialEntry: '/product/linen-wrap-dress' });

    expect(
      await screen.findByRole('heading', { name: 'Linen Wrap Dress' }),
    ).toBeInTheDocument();

    const small = screen.getByRole('button', { name: 'S' });
    const medium = screen.getByRole('button', { name: 'M' });
    expect(small).toBeEnabled();
    expect(medium).toBeDisabled();

    const addToBag = screen.getByRole('button', { name: /add to bag/i });
    expect(addToBag).toBeDisabled();
    expect(addToBag).toHaveAccessibleDescription(
      /select a colour and size to add this piece to your bag/i,
    );

    await user.click(small);

    expect(small).toHaveAttribute('aria-pressed', 'true');
    expect(
      await screen.findByText(/only 2 left in stock/i),
    ).toBeInTheDocument();
    expect(screen.getByText('Size S')).toBeInTheDocument();
    expect(addToBag).toBeEnabled();
    expect(addToBag).toHaveAccessibleDescription(
      /prices and stock are confirmed by the store/i,
    );
  });

  it('redirects a guest to sign in and returns to the same product after adding to bag', async () => {
    const user = userEvent.setup();
    const { router } = renderApp({
      initialEntry: '/product/linen-wrap-dress',
    });

    await screen.findByRole('heading', { name: 'Linen Wrap Dress' });
    await user.click(screen.getByRole('button', { name: 'S' }));
    await user.click(screen.getByRole('button', { name: /add to bag/i }));

    expect(
      await screen.findByRole('heading', { name: /welcome back/i }),
    ).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/login');
    expect(router.state.location.search).toBe(
      '?returnTo=%2Fproduct%2Flinen-wrap-dress',
    );
  });

  it('adds the selected variant to the server cart, updates the badge and opens the bag drawer', async () => {
    const user = userEvent.setup();
    let addedBody: Record<string, unknown> | null = null;
    let cartAfterAdd = TEST_CART_EMPTY;
    server.use(
      http.post('*/api/v1/auth/refresh', () =>
        HttpResponse.json(CUSTOMER_SESSION),
      ),
      http.get('*/api/v1/cart', () => HttpResponse.json(cartAfterAdd)),
      http.post('*/api/v1/cart/items', async ({ request }) => {
        addedBody = (await request.json()) as Record<string, unknown>;
        cartAfterAdd = TEST_CART_ONE;
        return HttpResponse.json(TEST_CART_ONE);
      }),
    );
    renderApp({ initialEntry: '/product/linen-wrap-dress' });

    await screen.findByRole('heading', { name: 'Linen Wrap Dress' });
    await user.click(screen.getByRole('button', { name: 'S' }));
    await user.click(screen.getByRole('button', { name: /add to bag/i }));

    expect(
      await screen.findByText(/was added to your bag/i),
    ).toBeInTheDocument();
    expect(addedBody).toEqual({ variantId: 2001, quantity: 1 });

    const bagButton = await screen.findByRole('button', {
      name: 'Shopping bag (1 item)',
    });
    await user.click(bagButton);

    const dialog = await screen.findByRole('dialog', { name: 'Your bag' });
    expect(within(dialog).getByText('Linen Wrap Dress')).toBeInTheDocument();
    expect(
      within(dialog).getByRole('link', { name: 'Checkout' }),
    ).toHaveAttribute('href', '/checkout');
  });

  it('shows the server stock error naming the line when add-to-bag fails', async () => {
    const user = userEvent.setup();
    server.use(
      http.post('*/api/v1/auth/refresh', () =>
        HttpResponse.json(CUSTOMER_SESSION),
      ),
      http.post('*/api/v1/cart/items', () =>
        problemResponse({
          code: 'INSUFFICIENT_STOCK',
          status: 409,
          title: 'Insufficient stock',
          detail: 'Only 0 units of Linen Wrap Dress (Blush / S) are available.',
        }),
      ),
    );
    renderApp({ initialEntry: '/product/linen-wrap-dress' });

    await screen.findByRole('heading', { name: 'Linen Wrap Dress' });
    await user.click(screen.getByRole('button', { name: 'S' }));
    await user.click(screen.getByRole('button', { name: /add to bag/i }));

    expect(
      await screen.findByText(
        'Only 0 units of Linen Wrap Dress (Blush / S) are available.',
      ),
    ).toBeInTheDocument();
  });

  it('swaps the gallery and size list when another colour is selected', async () => {
    const user = userEvent.setup();
    renderApp({ initialEntry: '/product/linen-wrap-dress' });

    expect(
      await screen.findByRole('img', { name: 'Blush front' }),
    ).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Sage' }));

    expect(
      await screen.findByRole('img', { name: 'Sage front' }),
    ).toBeInTheDocument();
    expect(
      screen.queryByRole('img', { name: 'Blush front' }),
    ).not.toBeInTheDocument();

    expect(screen.queryByRole('button', { name: 'S' })).toBeNull();
    const large = screen.getByRole('button', { name: 'L' });
    expect(large).toBeEnabled();
    await user.click(large);
    expect(await screen.findByText('In stock')).toBeInTheDocument();
    expect(screen.getByText('LKR 6,500.00')).toBeInTheDocument();
  });

  it('shows a not-found state for a draft or archived product (404)', async () => {
    renderApp({ initialEntry: '/product/hidden-draft-piece' });

    expect(
      await screen.findByText(/this piece isn.t available/i),
    ).toBeInTheDocument();
    expect(
      screen.getByRole('link', { name: /browse the shop/i }),
    ).toHaveAttribute('href', '/shop');
  });
});

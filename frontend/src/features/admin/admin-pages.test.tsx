import { http, HttpResponse } from 'msw';
import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import { ADMIN_SESSION, CUSTOMER_SESSION } from '../../test/fixtures/auth';
import {
  ADMIN_CATEGORIES,
  ADMIN_COLORS,
  ADMIN_PRODUCT_DETAIL,
  ADMIN_PRODUCT_SUMMARIES,
  ADMIN_SIZES,
  TEST_INVENTORY,
  TEST_MOVEMENTS,
  pageOf,
} from '../../test/fixtures/catalog';
import { problemResponse } from '../../test/mocks/handlers';
import { server } from '../../test/mocks/server';
import { renderApp } from '../../test/renderApp';

function signInAdmin() {
  server.use(
    http.post('*/api/v1/auth/refresh', () => HttpResponse.json(ADMIN_SESSION)),
  );
}

function adminCatalogueHandlers() {
  server.use(
    http.get('*/api/v1/admin/categories', () =>
      HttpResponse.json(ADMIN_CATEGORIES),
    ),
    http.get('*/api/v1/admin/colors', () => HttpResponse.json(ADMIN_COLORS)),
    http.get('*/api/v1/admin/sizes', () => HttpResponse.json(ADMIN_SIZES)),
  );
}

describe('Admin catalogue route guards', () => {
  it('redirects a guest from admin catalogue routes to login with returnTo', async () => {
    const { router } = renderApp({ initialEntry: '/admin/inventory' });

    expect(
      await screen.findByRole('heading', { name: /welcome back/i }),
    ).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/login');
    expect(router.state.location.search).toBe('?returnTo=%2Fadmin%2Finventory');
  });

  it('redirects an authenticated customer away from admin product routes', async () => {
    server.use(
      http.post('*/api/v1/auth/refresh', () =>
        HttpResponse.json(CUSTOMER_SESSION),
      ),
    );
    const { router } = renderApp({ initialEntry: '/admin/products' });

    expect(
      await screen.findByRole('heading', { name: /softly made/i }),
    ).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/');
  });
});

describe('Admin product editor', () => {
  it('shows admin navigation links in the shell', async () => {
    signInAdmin();
    adminCatalogueHandlers();
    server.use(
      http.get('*/api/v1/admin/products', () =>
        HttpResponse.json(pageOf(ADMIN_PRODUCT_SUMMARIES)),
      ),
    );
    renderApp({ initialEntry: '/admin/products' });

    expect(
      await screen.findByRole('heading', { name: 'Products' }),
    ).toBeInTheDocument();
    const nav = await screen.findByRole('navigation', { name: 'Admin' });
    expect(within(nav).getByRole('link', { name: 'Products' })).toHaveAttribute(
      'href',
      '/admin/products',
    );
    expect(
      within(nav).getByRole('link', { name: 'Categories' }),
    ).toHaveAttribute('href', '/admin/categories');
    expect(
      within(nav).getByRole('link', { name: 'Colours & sizes' }),
    ).toHaveAttribute('href', '/admin/attributes');
    expect(
      within(nav).getByRole('link', { name: 'Inventory' }),
    ).toHaveAttribute('href', '/admin/inventory');
    expect(
      await screen.findByRole('link', { name: 'Edit Linen Wrap Dress' }),
    ).toHaveAttribute('href', '/admin/products/101/edit');
  });

  it('keeps publish disabled with an explanation until an active variant and primary image exist', async () => {
    signInAdmin();
    adminCatalogueHandlers();
    server.use(
      http.get('*/api/v1/admin/products/101', () =>
        HttpResponse.json({
          ...ADMIN_PRODUCT_DETAIL,
          images: [],
          variants: [],
        }),
      ),
    );
    renderApp({ initialEntry: '/admin/products/101/edit' });

    expect(
      await screen.findByRole('heading', { name: 'Linen Wrap Dress' }),
    ).toBeInTheDocument();

    const publish = screen.getByRole('button', { name: 'Publish product' });
    expect(publish).toBeDisabled();
    expect(publish).toHaveAccessibleDescription(
      /to publish, add an active variant and a primary image/i,
    );
    expect(
      screen.getByText(
        /to publish, add an active variant and a primary image/i,
      ),
    ).toBeInTheDocument();
  });

  it('enables publish when the product has an active variant and a primary image', async () => {
    signInAdmin();
    adminCatalogueHandlers();
    server.use(
      http.get('*/api/v1/admin/products/101', () =>
        HttpResponse.json(ADMIN_PRODUCT_DETAIL),
      ),
    );
    renderApp({ initialEntry: '/admin/products/101/edit' });

    expect(
      await screen.findByRole('heading', { name: 'Linen Wrap Dress' }),
    ).toBeInTheDocument();
    expect(
      screen.getByRole('button', { name: 'Publish product' }),
    ).toBeEnabled();
  });

  it('prompts to reload on 409 STALE_RESOURCE and refetches the latest version', async () => {
    signInAdmin();
    adminCatalogueHandlers();
    let detailLoads = 0;
    const bodies: unknown[] = [];
    server.use(
      http.get('*/api/v1/admin/products/101', () => {
        detailLoads += 1;
        return HttpResponse.json(ADMIN_PRODUCT_DETAIL);
      }),
      http.put('*/api/v1/admin/products/101', async ({ request }) => {
        bodies.push(await request.json());
        return problemResponse({
          code: 'STALE_RESOURCE',
          status: 409,
          title: 'Stale resource',
          detail: 'Product was modified by another request.',
        });
      }),
    );

    const user = userEvent.setup();
    renderApp({ initialEntry: '/admin/products/101/edit' });

    expect(
      await screen.findByRole('heading', { name: 'Linen Wrap Dress' }),
    ).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Save details' }));

    expect(
      await screen.findByText(/changed elsewhere since you opened it/i),
    ).toBeInTheDocument();
    expect(bodies[0]).toMatchObject({ version: 2, status: 'DRAFT' });

    await user.click(screen.getByRole('button', { name: 'Reload latest' }));

    await waitFor(() => {
      expect(detailLoads).toBe(2);
    });
    expect(
      screen.queryByText(/changed elsewhere since you opened it/i),
    ).toBeNull();
  });

  it('shows friendly errors for 413 and 415 image upload failures', async () => {
    signInAdmin();
    adminCatalogueHandlers();
    let uploads = 0;
    server.use(
      http.get('*/api/v1/admin/products/101', () =>
        HttpResponse.json(ADMIN_PRODUCT_DETAIL),
      ),
      http.post('*/api/v1/admin/products/101/images', () => {
        uploads += 1;
        if (uploads === 1) {
          return problemResponse({
            code: 'FILE_TOO_LARGE',
            status: 413,
            title: 'File too large',
            detail: 'Image exceeds 5 MB.',
          });
        }
        return problemResponse({
          code: 'UNSUPPORTED_MEDIA_TYPE',
          status: 415,
          title: 'Unsupported media type',
          detail: 'Content is not an allowed image type.',
        });
      }),
    );

    const user = userEvent.setup();
    renderApp({ initialEntry: '/admin/products/101/edit' });

    expect(
      await screen.findByRole('heading', { name: 'Linen Wrap Dress' }),
    ).toBeInTheDocument();

    const uploadForm = screen.getByRole('form', { name: 'Upload image' });
    const file = new File(['not really a png'], 'photo.png', {
      type: 'image/png',
    });
    await user.upload(within(uploadForm).getByLabelText('Image file'), file);
    await user.type(within(uploadForm).getByLabelText('Alt text'), 'Front');
    await user.click(
      within(uploadForm).getByRole('button', { name: 'Upload image' }),
    );

    expect(
      await screen.findByText(/larger than the 5 MB limit/i),
    ).toBeInTheDocument();

    await user.click(
      within(uploadForm).getByRole('button', { name: 'Upload image' }),
    );
    expect(
      await screen.findByText(/only jpeg, png or webp images are accepted/i),
    ).toBeInTheDocument();
    expect(uploads).toBe(2);
  });
});

describe('Admin inventory page', () => {
  it('filters low stock, shows INVENTORY_BELOW_RESERVED, records stock in and opens the ledger', async () => {
    signInAdmin();
    const requests: URL[] = [];
    const posted: unknown[] = [];
    server.use(
      http.get('*/api/v1/admin/inventory', ({ request }) => {
        requests.push(new URL(request.url));
        return HttpResponse.json(pageOf(TEST_INVENTORY));
      }),
      http.post('*/api/v1/admin/inventory/adjustments', async ({ request }) => {
        const body = (await request.json()) as {
          variantId: number;
          type: string;
          onHandDelta: number;
          reason?: string;
        };
        posted.push(body);
        if (body.type === 'ADJUSTMENT') {
          return problemResponse({
            code: 'INVENTORY_BELOW_RESERVED',
            status: 409,
            title: 'Inventory below reserved',
            detail: 'On-hand cannot fall below reserved quantity.',
          });
        }
        return HttpResponse.json({
          ...TEST_INVENTORY[0]!,
          quantityOnHand: 5,
          availableQuantity: 4,
        });
      }),
      http.get('*/api/v1/admin/inventory/:variantId/movements', () =>
        HttpResponse.json(pageOf(TEST_MOVEMENTS)),
      ),
    );

    const user = userEvent.setup();
    renderApp({ initialEntry: '/admin/inventory' });

    expect(
      await screen.findByRole('heading', { name: 'Stock' }),
    ).toBeInTheDocument();
    expect(await screen.findByText('LWD-BLUSH-S')).toBeInTheDocument();

    await user.click(screen.getByLabelText('Low stock only'));
    await waitFor(() => {
      expect(requests.at(-1)?.searchParams.get('lowStock')).toBe('true');
    });

    await user.click(
      screen.getByRole('button', { name: 'Adjust LWD-BLUSH-S' }),
    );
    let dialog = await screen.findByRole('dialog', { name: 'Adjust stock' });
    await user.type(
      within(dialog).getByLabelText('Change in on-hand stock'),
      '-5',
    );
    await user.type(
      within(dialog).getByLabelText('Reason'),
      'Damaged in studio',
    );
    await user.click(
      within(dialog).getByRole('button', { name: 'Apply adjustment' }),
    );

    expect(
      await within(dialog).findByText(
        /cannot be adjusted below the quantity reserved/i,
      ),
    ).toBeInTheDocument();
    expect(posted[0]).toEqual({
      variantId: 2001,
      type: 'ADJUSTMENT',
      onHandDelta: -5,
      reason: 'Damaged in studio',
    });

    await user.click(within(dialog).getByRole('button', { name: 'Close' }));
    expect(screen.queryByRole('dialog')).toBeNull();

    await user.click(
      screen.getByRole('button', { name: 'Stock in LWD-BLUSH-S' }),
    );
    dialog = await screen.findByRole('dialog', { name: 'Stock in' });
    await user.type(within(dialog).getByLabelText('Quantity to add'), '3');
    await user.click(
      within(dialog).getByRole('button', { name: 'Record stock in' }),
    );

    await waitFor(() => {
      expect(screen.queryByRole('dialog')).toBeNull();
    });
    expect(posted[1]).toEqual({
      variantId: 2001,
      type: 'STOCK_IN',
      onHandDelta: 3,
    });

    await user.click(
      screen.getByRole('button', { name: 'Ledger LWD-BLUSH-S' }),
    );
    const ledger = await screen.findByRole('dialog', { name: 'Stock ledger' });
    expect(await within(ledger).findByText('STOCK_IN')).toBeInTheDocument();
    expect(within(ledger).getByText('Initial delivery')).toBeInTheDocument();
    expect(within(ledger).getByText('+5')).toBeInTheDocument();
  });
});

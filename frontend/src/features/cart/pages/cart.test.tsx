import { http, HttpResponse } from 'msw';
import { screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import { CUSTOMER_SESSION } from '../../../test/fixtures/auth';
import {
  TEST_CART_BLOCKED,
  TEST_CART_INSUFFICIENT,
  TEST_CART_LOW_STOCK,
  TEST_CART_ONE,
} from '../../../test/fixtures/orders';
import { server } from '../../../test/mocks/server';
import { renderApp } from '../../../test/renderApp';
import type { CartResponse } from '../model/types';

function mockAuthenticatedCart(initial: CartResponse) {
  let current = initial;
  server.use(
    http.post('*/api/v1/auth/refresh', () =>
      HttpResponse.json(CUSTOMER_SESSION),
    ),
    http.get('*/api/v1/cart', () => HttpResponse.json(current)),
  );
  return {
    setCart(next: CartResponse) {
      current = next;
    },
  };
}

describe('CartPage and bag drawer', () => {
  it('shows unavailable-line warnings, blocks checkout and clears them after explicit removal', async () => {
    const user = userEvent.setup();
    const cart = mockAuthenticatedCart(TEST_CART_BLOCKED);
    let removedVariant: string | null = null;
    server.use(
      http.delete('*/api/v1/cart/items/:variantId', ({ params }) => {
        removedVariant = String(params['variantId']);
        cart.setCart(TEST_CART_ONE);
        return new HttpResponse(null, { status: 204 });
      }),
    );
    renderApp({ initialEntry: '/cart' });

    expect(
      await screen.findByRole('heading', { name: 'Your bag' }),
    ).toBeInTheDocument();
    expect(
      await screen.findByText(/is no longer available\. Remove this line/i),
    ).toBeInTheDocument();
    expect(
      screen.getByText('Remove or fix the highlighted lines before checkout.'),
    ).toBeInTheDocument();
    expect(
      screen.queryByRole('link', { name: 'Proceed to checkout' }),
    ).toBeNull();
    expect(
      screen.getByText('Proceed to checkout', { selector: 'span' }),
    ).toHaveAttribute('aria-disabled', 'true');
    expect(
      await screen.findByRole('button', { name: 'Shopping bag (2 items)' }),
    ).toBeInTheDocument();

    const unavailableArticle = screen
      .getByText(/is no longer available\. Remove this line/i)
      .closest('article');
    expect(unavailableArticle).not.toBeNull();
    if (!unavailableArticle) {
      return;
    }
    await user.click(
      within(unavailableArticle).getByRole('button', { name: 'Remove' }),
    );

    expect(removedVariant).toBe('2003');
    expect(
      await screen.findByRole('link', { name: 'Proceed to checkout' }),
    ).toHaveAttribute('href', '/checkout');
    expect(
      screen.queryByText(/is no longer available\. Remove this line/i),
    ).toBeNull();
    expect(
      await screen.findByRole('button', { name: 'Shopping bag (1 item)' }),
    ).toBeInTheDocument();
  });

  it('shows a low-stock info note on the bag page and keeps Proceed to checkout enabled', async () => {
    mockAuthenticatedCart(TEST_CART_LOW_STOCK);
    renderApp({ initialEntry: '/cart' });

    expect(
      await screen.findByRole('heading', { name: 'Your bag' }),
    ).toBeInTheDocument();
    expect(
      await screen.findByText('Only 5 left in stock.'),
    ).toBeInTheDocument();
    expect(
      screen.queryByText(
        'Remove or fix the highlighted lines before checkout.',
      ),
    ).toBeNull();
    expect(
      screen.getByRole('link', { name: 'Proceed to checkout' }),
    ).toHaveAttribute('href', '/checkout');
  });

  it('blocks checkout on the bag page for insufficient-stock lines with explicit resolution guidance', async () => {
    mockAuthenticatedCart(TEST_CART_INSUFFICIENT);
    renderApp({ initialEntry: '/cart' });

    expect(
      await screen.findByText(
        /Only 1 available for Linen Wrap Dress \(Blush \/ M\)\. Reduce the quantity or remove this line\./i,
      ),
    ).toBeInTheDocument();
    expect(
      screen.getByText('Remove or fix the highlighted lines before checkout.'),
    ).toBeInTheDocument();
    expect(
      screen.queryByRole('link', { name: 'Proceed to checkout' }),
    ).toBeNull();
    expect(
      screen.getByText('Proceed to checkout', { selector: 'span' }),
    ).toHaveAttribute('aria-disabled', 'true');
  });

  it('shows a low-stock info note in the bag drawer with Checkout enabled', async () => {
    const user = userEvent.setup();
    mockAuthenticatedCart(TEST_CART_LOW_STOCK);
    renderApp({ initialEntry: '/shop' });

    const bagButton = await screen.findByRole('button', {
      name: 'Shopping bag (1 item)',
    });
    await user.click(bagButton);

    const dialog = await screen.findByRole('dialog', { name: 'Your bag' });
    expect(
      within(dialog).getByText('Only 5 left in stock.'),
    ).toBeInTheDocument();
    expect(
      within(dialog).queryByText(/some lines need attention before checkout/i),
    ).toBeNull();
    expect(
      within(dialog).getByRole('link', { name: 'Checkout' }),
    ).toHaveAttribute('href', '/checkout');
  });

  it('blocks checkout in the bag drawer for insufficient-stock lines', async () => {
    const user = userEvent.setup();
    mockAuthenticatedCart(TEST_CART_INSUFFICIENT);
    renderApp({ initialEntry: '/shop' });

    const bagButton = await screen.findByRole('button', {
      name: 'Shopping bag (2 items)',
    });
    await user.click(bagButton);

    const dialog = await screen.findByRole('dialog', { name: 'Your bag' });
    expect(
      within(dialog).getByText(
        'Only 1 available - reduce quantity in your bag.',
      ),
    ).toBeInTheDocument();
    expect(
      within(dialog).getByText(/some lines need attention before checkout/i),
    ).toBeInTheDocument();
    expect(within(dialog).queryByRole('link', { name: 'Checkout' })).toBeNull();
    expect(
      within(dialog).getByText('Checkout', { selector: 'span' }),
    ).toHaveAttribute('aria-disabled', 'true');
  });

  it('opens the bag drawer from the header and disables checkout while lines need attention', async () => {
    const user = userEvent.setup();
    mockAuthenticatedCart(TEST_CART_BLOCKED);
    renderApp({ initialEntry: '/shop' });

    const bagButton = await screen.findByRole('button', {
      name: 'Shopping bag (2 items)',
    });
    await user.click(bagButton);

    const dialog = await screen.findByRole('dialog', { name: 'Your bag' });
    expect(within(dialog).getAllByText('Linen Wrap Dress')).toHaveLength(2);
    expect(within(dialog).getByText('Sage / L - Qty 1')).toBeInTheDocument();
    expect(
      within(dialog).getByText(/some lines need attention before checkout/i),
    ).toBeInTheDocument();
    expect(within(dialog).queryByRole('link', { name: 'Checkout' })).toBeNull();
    expect(
      within(dialog).getByText('Checkout', { selector: 'span' }),
    ).toHaveAttribute('aria-disabled', 'true');
    expect(
      within(dialog).getByRole('link', { name: 'View bag' }),
    ).toHaveAttribute('href', '/cart');

    await user.click(within(dialog).getByRole('button', { name: 'Close' }));
    expect(screen.queryByRole('dialog', { name: 'Your bag' })).toBeNull();
  });

  it('portals the bag drawer to document.body and closes it with Escape or the overlay', async () => {
    const user = userEvent.setup();
    mockAuthenticatedCart(TEST_CART_ONE);
    renderApp({ initialEntry: '/shop' });

    const bagButton = await screen.findByRole('button', {
      name: 'Shopping bag (1 item)',
    });
    await user.click(bagButton);

    let dialog = await screen.findByRole('dialog', { name: 'Your bag' });
    const drawerRoot = dialog.parentElement;
    expect(drawerRoot).not.toBeNull();
    expect(drawerRoot?.parentElement).toBe(document.body);
    expect(screen.getByRole('banner')).not.toContainElement(
      drawerRoot as HTMLElement,
    );
    expect(drawerRoot).toHaveClass('h-dvh');
    expect(document.body.style.overflow).toBe('hidden');
    expect(within(dialog).getByRole('button', { name: 'Close' })).toHaveFocus();

    await user.keyboard('{Escape}');
    expect(screen.queryByRole('dialog', { name: 'Your bag' })).toBeNull();
    expect(document.body.style.overflow).toBe('');
    expect(bagButton).toHaveFocus();

    await user.click(bagButton);
    dialog = await screen.findByRole('dialog', { name: 'Your bag' });
    await user.click(
      within(dialog.parentElement as HTMLElement).getByRole('button', {
        name: 'Close bag',
      }),
    );
    expect(screen.queryByRole('dialog', { name: 'Your bag' })).toBeNull();
    expect(document.body.style.overflow).toBe('');
    expect(bagButton).toHaveFocus();
  });

  it('sends the guest bag button to login with a returnTo for the cart', async () => {
    const user = userEvent.setup();
    const { router } = renderApp({ initialEntry: '/shop' });

    await user.click(
      await screen.findByRole('button', { name: 'Shopping bag, empty' }),
    );

    expect(
      await screen.findByRole('heading', { name: /welcome back/i }),
    ).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/login');
    expect(router.state.location.search).toBe('?returnTo=%2Fcart');
  });
});

import { http, HttpResponse } from 'msw';
import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import { getAccessToken } from '../../features/auth/session/authSession';
import {
  getCartBadgeCount,
  setCartBadgeCount,
} from '../../features/cart/cartBadge';
import { ADMIN_SESSION, CUSTOMER_SESSION } from '../../test/fixtures/auth';
import { server } from '../../test/mocks/server';
import { renderApp } from '../../test/renderApp';

describe('Landing page auth navigation', () => {
  it('shows guest sign-in and create-account links', async () => {
    renderApp({ initialEntry: '/' });

    const signIn = await screen.findByRole('link', { name: 'Sign in' });
    const createAccount = screen.getByRole('link', {
      name: 'Create account',
    });

    expect(signIn).toHaveAttribute('href', '/login');
    expect(createAccount).toHaveAttribute('href', '/register');
    expect(signIn).toHaveClass('min-h-touch');
    expect(createAccount).toHaveClass('min-h-touch');
    expect(screen.queryByRole('button', { name: /sign out/i })).toBeNull();
  });

  it('shows account and sign-out links to a customer but no admin link', async () => {
    server.use(
      http.post('*/api/v1/auth/refresh', () =>
        HttpResponse.json(CUSTOMER_SESSION),
      ),
    );
    renderApp({ initialEntry: '/' });

    const account = await screen.findByRole('link', { name: 'Account' });
    const signOut = screen.getByRole('button', { name: 'Sign out' });

    expect(account).toHaveAttribute('href', '/account/profile');
    expect(account).toHaveClass('min-h-touch');
    expect(signOut).toHaveClass('min-h-touch');
    expect(screen.queryByRole('link', { name: 'Admin' })).toBeNull();
    expect(screen.queryByRole('link', { name: 'Sign in' })).toBeNull();
  });

  it('shows the admin link to a signed-in admin', async () => {
    server.use(
      http.post('*/api/v1/auth/refresh', () =>
        HttpResponse.json(ADMIN_SESSION),
      ),
    );
    renderApp({ initialEntry: '/' });

    const admin = await screen.findByRole('link', { name: 'Admin' });

    expect(admin).toHaveAttribute('href', '/admin');
    expect(screen.getByRole('link', { name: 'Account' })).toHaveAttribute(
      'href',
      '/account/profile',
    );
    expect(
      screen.getByRole('button', { name: 'Sign out' }),
    ).toBeInTheDocument();
  });

  it('signs out from the landing navigation and clears the session', async () => {
    let logoutCalls = 0;
    server.use(
      http.post('*/api/v1/auth/refresh', () =>
        HttpResponse.json(CUSTOMER_SESSION),
      ),
      http.post('*/api/v1/auth/logout', ({ request }) => {
        logoutCalls += 1;
        expect(request.headers.get('x-requested-with')).toBe('XMLHttpRequest');
        return new HttpResponse(null, { status: 204 });
      }),
    );
    setCartBadgeCount(2);

    const user = userEvent.setup();
    const { router } = renderApp({ initialEntry: '/' });
    await screen.findByRole('link', { name: 'Account' });
    expect(getAccessToken()).toBe(CUSTOMER_SESSION.accessToken);

    await user.click(screen.getByRole('button', { name: 'Sign out' }));

    expect(
      await screen.findByRole('link', { name: 'Sign in' }),
    ).toHaveAttribute('href', '/login');
    await waitFor(() => {
      expect(logoutCalls).toBe(1);
      expect(getAccessToken()).toBeNull();
    });
    expect(router.state.location.pathname).toBe('/');
    expect(getCartBadgeCount()).toBe(0);
    expect(screen.queryByRole('link', { name: 'Account' })).toBeNull();
  });
});

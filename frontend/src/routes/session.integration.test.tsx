import { http, HttpResponse } from 'msw';
import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import { getAccessToken } from '../features/auth/session/authSession';
import {
  getCartBadgeCount,
  setCartBadgeCount,
} from '../features/cart/cartBadge';
import { server } from '../test/mocks/server';
import { problemResponse } from '../test/mocks/handlers';
import {
  ADMIN_SESSION,
  CUSTOMER_PROFILE,
  CUSTOMER_SESSION,
} from '../test/fixtures/auth';
import { TEST_CART_ONE } from '../test/fixtures/orders';
import { renderApp } from '../test/renderApp';

describe('Session bootstrap and route guards', () => {
  it('redirects a guest from a protected page to login with an encoded returnTo', async () => {
    const { router } = renderApp({
      initialEntry: '/account/profile?tab=details',
    });

    expect(
      await screen.findByRole('heading', { name: /welcome back/i }),
    ).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/login');
    expect(router.state.location.search).toBe(
      '?returnTo=%2Faccount%2Fprofile%3Ftab%3Ddetails',
    );
    expect(getAccessToken()).toBeNull();
    expect(window.localStorage.length).toBe(0);
    expect(window.sessionStorage.length).toBe(0);
  });

  it('redirects a guest from the admin route tree to login', async () => {
    const { router } = renderApp({ initialEntry: '/admin' });

    expect(
      await screen.findByRole('heading', { name: /welcome back/i }),
    ).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/login');
    expect(router.state.location.search).toBe('?returnTo=%2Fadmin');
  });

  it('shows a checking-session state and never flashes protected content while bootstrap is pending', async () => {
    let releaseRefresh!: () => void;
    const gate = new Promise<void>((resolve) => {
      releaseRefresh = resolve;
    });
    server.use(
      http.post('*/api/v1/auth/refresh', async () => {
        await gate;
        return HttpResponse.json(CUSTOMER_SESSION);
      }),
      http.get('*/api/v1/account/profile', () =>
        HttpResponse.json(CUSTOMER_PROFILE),
      ),
    );

    renderApp({ initialEntry: '/account/profile' });

    expect(screen.getByText(/checking your session/i)).toBeInTheDocument();
    expect(
      screen.queryByRole('heading', { name: /your profile/i }),
    ).not.toBeInTheDocument();

    releaseRefresh();

    expect(
      await screen.findByRole('heading', { name: /your profile/i }),
    ).toBeInTheDocument();
  });

  it('restores the session on first load with one shared refresh even in StrictMode, keeping tokens out of web storage', async () => {
    let refreshCalls = 0;
    server.use(
      http.post('*/api/v1/auth/refresh', () => {
        refreshCalls += 1;
        return HttpResponse.json(CUSTOMER_SESSION);
      }),
      http.get('*/api/v1/account/profile', () =>
        HttpResponse.json(CUSTOMER_PROFILE),
      ),
    );

    const { router } = renderApp({
      initialEntry: '/account/profile',
      strictMode: true,
    });

    expect(
      await screen.findByRole('heading', { name: /your profile/i }),
    ).toBeInTheDocument();
    expect(refreshCalls).toBe(1);
    expect(router.state.location.pathname).toBe('/account/profile');
    expect(getAccessToken()).toBe(CUSTOMER_SESSION.accessToken);
    expect(await screen.findByLabelText('First name')).toHaveValue('Amaya');
    expect(screen.getAllByText(CUSTOMER_PROFILE.email).length).toBeGreaterThan(
      0,
    );
    expect(
      screen.getByRole('button', { name: /sign out/i }),
    ).toBeInTheDocument();
    expect(screen.queryByRole('link', { name: /^admin$/i })).toBeNull();
    expect(window.localStorage.length).toBe(0);
    expect(window.sessionStorage.length).toBe(0);
  });

  it('redirects an authenticated customer away from the admin route tree', async () => {
    server.use(
      http.post('*/api/v1/auth/refresh', () =>
        HttpResponse.json(CUSTOMER_SESSION),
      ),
    );
    const { router } = renderApp({ initialEntry: '/admin' });

    expect(
      await screen.findByRole('heading', { name: /softly made/i }),
    ).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/');
    expect(
      screen.queryByRole('heading', { name: /admin workspace/i }),
    ).not.toBeInTheDocument();
  });

  it('lets a bootstrapped admin reach the lazy-loaded /admin shell placeholder', async () => {
    let refreshCalls = 0;
    server.use(
      http.post('*/api/v1/auth/refresh', () => {
        refreshCalls += 1;
        return HttpResponse.json(ADMIN_SESSION);
      }),
    );
    const { router } = renderApp({ initialEntry: '/admin' });

    expect(
      await screen.findByRole('heading', { name: /admin workspace/i }),
    ).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/admin');
    expect(refreshCalls).toBe(1);
  });

  it('clears session state, resets the cart badge and query cache, and redirects with a sanitised returnTo when refresh fails', async () => {
    let refreshCalls = 0;
    server.use(
      http.post('*/api/v1/auth/refresh', () => {
        refreshCalls += 1;
        if (refreshCalls === 1) {
          return HttpResponse.json(CUSTOMER_SESSION);
        }
        return problemResponse({
          code: 'INVALID_TOKEN',
          status: 401,
          title: 'Invalid token',
          detail: 'The session is not valid.',
        });
      }),
      http.get('*/api/v1/account/profile', () =>
        problemResponse({
          code: 'TOKEN_EXPIRED',
          status: 401,
          title: 'Token expired',
          detail: 'The access token has expired.',
        }),
      ),
    );
    setCartBadgeCount(3);

    const { router, queryClient } = renderApp({
      initialEntry: '/account/profile?tab=details',
    });

    expect(
      await screen.findByRole('heading', { name: /welcome back/i }),
    ).toBeInTheDocument();
    expect(refreshCalls).toBe(2);
    expect(router.state.location.pathname).toBe('/login');
    expect(router.state.location.search).toBe(
      '?returnTo=%2Faccount%2Fprofile%3Ftab%3Ddetails',
    );
    expect(getAccessToken()).toBeNull();
    expect(getCartBadgeCount()).toBe(0);
    expect(queryClient.getQueryCache().getAll()).toHaveLength(0);
    expect(window.localStorage.length).toBe(0);
    expect(window.sessionStorage.length).toBe(0);
  });

  it('signs out from the account shell, revoking the session and resetting state', async () => {
    let logoutCalls = 0;
    server.use(
      http.post('*/api/v1/auth/refresh', () =>
        HttpResponse.json(CUSTOMER_SESSION),
      ),
      http.get('*/api/v1/account/profile', () =>
        HttpResponse.json(CUSTOMER_PROFILE),
      ),
      http.post('*/api/v1/auth/logout', ({ request }) => {
        logoutCalls += 1;
        expect(request.headers.get('x-requested-with')).toBe('XMLHttpRequest');
        return new HttpResponse(null, { status: 204 });
      }),
    );
    setCartBadgeCount(2);

    const user = userEvent.setup();
    const { router, queryClient } = renderApp({
      initialEntry: '/account/profile',
    });
    expect(
      await screen.findByRole('heading', { name: /your profile/i }),
    ).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: /sign out/i }));

    await waitFor(() => {
      expect(router.state.location.pathname).toBe('/');
    });
    expect(logoutCalls).toBe(1);
    expect(getAccessToken()).toBeNull();
    expect(getCartBadgeCount()).toBe(0);
    // The profile query cache was cleared; only the landing page's health
    // query may exist after the redirect home.
    expect(
      queryClient
        .getQueryCache()
        .getAll()
        .some((query) => query.queryKey[0] === 'account'),
    ).toBe(false);
  });

  it.each([
    ['/cart', '/cart'],
    ['/checkout', '/checkout'],
    [
      '/checkout/result?order=CD-20261228-ONL12345',
      '/checkout/result?order=CD-20261228-ONL12345',
    ],
    [
      '/fake-gateway?order=CD-20261228-ONL12345&payment=FAKE-1',
      '/fake-gateway?order=CD-20261228-ONL12345&payment=FAKE-1',
    ],
    ['/account/addresses', '/account/addresses'],
    ['/account/orders', '/account/orders'],
    [
      '/account/orders/CD-20261228-COD12345',
      '/account/orders/CD-20261228-COD12345',
    ],
    ['/admin/orders', '/admin/orders'],
  ])(
    'redirects a guest from %s to login with the Phase 3 returnTo',
    async (entry, returnTo) => {
      const { router } = renderApp({ initialEntry: entry });

      expect(
        await screen.findByRole('heading', { name: /welcome back/i }),
      ).toBeInTheDocument();
      expect(router.state.location.pathname).toBe('/login');
      expect(router.state.location.search).toBe(
        `?returnTo=${encodeURIComponent(returnTo)}`,
      );
    },
  );

  it('populates the header bag badge from the server cart after sign-in', async () => {
    server.use(
      http.post('*/api/v1/auth/refresh', () =>
        HttpResponse.json(CUSTOMER_SESSION),
      ),
      http.get('*/api/v1/cart', () => HttpResponse.json(TEST_CART_ONE)),
    );
    renderApp({ initialEntry: '/shop' });

    expect(
      await screen.findByRole('button', { name: 'Shopping bag (1 item)' }),
    ).toBeInTheDocument();
    expect(getCartBadgeCount()).toBe(1);
  });
});

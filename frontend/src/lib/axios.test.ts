import { http, HttpResponse } from 'msw';
import { describe, expect, it, vi } from 'vitest';
import { server } from '../test/mocks/server';
import { problemResponse } from '../test/mocks/handlers';
import {
  CUSTOMER_SESSION,
  CUSTOMER_USER,
  sessionFor,
} from '../test/fixtures/auth';
import {
  getCartBadgeCount,
  setCartBadgeCount,
} from '../features/cart/cartBadge';
import {
  getAccessToken,
  onSessionExpired,
  setSession,
} from '../features/auth/session/authSession';
import { httpClient, refreshOnce } from './axios';

const expiredProblem = () =>
  problemResponse({
    code: 'TOKEN_EXPIRED',
    status: 401,
    title: 'Token expired',
    detail: 'The access token has expired.',
  });

describe('Axios authentication interceptors', () => {
  it('attaches the in-memory bearer token to feature requests', async () => {
    setSession('memory-token', CUSTOMER_USER);
    let seenAuthorization: string | null = null;
    server.use(
      http.get('*/api/v1/probe/profile', ({ request }) => {
        seenAuthorization = request.headers.get('authorization');
        return HttpResponse.json({ ok: true });
      }),
    );

    await httpClient.get('/probe/profile');

    expect(seenAuthorization).toBe('Bearer memory-token');
  });

  it('refreshes once for three concurrent 401s and replays each request exactly once', async () => {
    setSession('expired-token', CUSTOMER_USER);
    let refreshCalls = 0;
    const endpointCalls: Record<string, number> = { a: 0, b: 0, c: 0 };

    server.use(
      http.post('*/api/v1/auth/refresh', async () => {
        refreshCalls += 1;
        await new Promise((resolve) => setTimeout(resolve, 25));
        return HttpResponse.json(sessionFor(CUSTOMER_USER, 'fresh-token'));
      }),
    );

    for (const key of ['a', 'b', 'c'] as const) {
      server.use(
        http.get(`*/api/v1/probe/${key}`, ({ request }) => {
          endpointCalls[key] = (endpointCalls[key] ?? 0) + 1;
          if (request.headers.get('authorization') === 'Bearer expired-token') {
            return expiredProblem();
          }
          if (request.headers.get('authorization') === 'Bearer fresh-token') {
            return HttpResponse.json({ key });
          }
          return problemResponse({
            code: 'INVALID_TOKEN',
            status: 401,
            title: 'Invalid token',
          });
        }),
      );
    }

    const results = await Promise.all([
      httpClient.get('/probe/a'),
      httpClient.get('/probe/b'),
      httpClient.get('/probe/c'),
    ]);

    expect(results.map((result) => result.data)).toEqual([
      { key: 'a' },
      { key: 'b' },
      { key: 'c' },
    ]);
    expect(refreshCalls).toBe(1);
    expect(endpointCalls).toEqual({ a: 2, b: 2, c: 2 });
    expect(getAccessToken()).toBe('fresh-token');
  });

  it('never retries a replayed request a second time when it still fails', async () => {
    setSession('expired-token', CUSTOMER_USER);
    let refreshCalls = 0;
    let endpointCalls = 0;

    server.use(
      http.post('*/api/v1/auth/refresh', () => {
        refreshCalls += 1;
        return HttpResponse.json(sessionFor(CUSTOMER_USER, 'fresh-token'));
      }),
      http.get('*/api/v1/probe/always-unauthorised', () => {
        endpointCalls += 1;
        return expiredProblem();
      }),
    );

    await expect(
      httpClient.get('/probe/always-unauthorised'),
    ).rejects.toMatchObject({ response: { status: 401 } });

    expect(refreshCalls).toBe(1);
    expect(endpointCalls).toBe(2);
  });

  it('clears state and resets the cart badge when the shared refresh fails', async () => {
    setSession('expired-token', CUSTOMER_USER);
    setCartBadgeCount(4);
    const expiredListener = vi.fn();
    const unsubscribe = onSessionExpired(expiredListener);
    let refreshCalls = 0;
    let endpointCalls = 0;

    server.use(
      http.post('*/api/v1/auth/refresh', () => {
        refreshCalls += 1;
        return problemResponse({
          code: 'INVALID_TOKEN',
          status: 401,
          title: 'Invalid token',
          detail: 'The session is not valid.',
        });
      }),
      http.get('*/api/v1/probe/fail-1', () => {
        endpointCalls += 1;
        return expiredProblem();
      }),
      http.get('*/api/v1/probe/fail-2', () => {
        endpointCalls += 1;
        return expiredProblem();
      }),
    );

    const outcomes = await Promise.allSettled([
      httpClient.get('/probe/fail-1'),
      httpClient.get('/probe/fail-2'),
    ]);
    unsubscribe();

    expect(outcomes.every((outcome) => outcome.status === 'rejected')).toBe(
      true,
    );
    expect(refreshCalls).toBe(1);
    expect(endpointCalls).toBe(2);
    expect(getAccessToken()).toBeNull();
    expect(getCartBadgeCount()).toBe(0);
    expect(expiredListener).toHaveBeenCalledTimes(1);
  });

  it('does not auto-refresh or attach a bearer token to auth endpoints', async () => {
    setSession('expired-token', CUSTOMER_USER);
    let seenAuthorization: string | null = 'not-set';
    let refreshCalls = 0;
    server.use(
      http.post('*/api/v1/auth/login', ({ request }) => {
        seenAuthorization = request.headers.get('authorization');
        return HttpResponse.json(CUSTOMER_SESSION);
      }),
      http.post('*/api/v1/auth/refresh', () => {
        refreshCalls += 1;
        return HttpResponse.json(CUSTOMER_SESSION);
      }),
    );

    await httpClient.post('/auth/login', { email: 'a@b.test', password: 'x' });

    expect(seenAuthorization).toBeNull();
    expect(refreshCalls).toBe(0);
  });

  it('shares a single in-flight refresh promise between direct callers', async () => {
    let refreshCalls = 0;
    server.use(
      http.post('*/api/v1/auth/refresh', () => {
        refreshCalls += 1;
        return HttpResponse.json(CUSTOMER_SESSION);
      }),
    );

    const [first, second] = await Promise.all([refreshOnce(), refreshOnce()]);

    expect(refreshCalls).toBe(1);
    expect(first.accessToken).toBe(CUSTOMER_SESSION.accessToken);
    expect(second.user.email).toBe(CUSTOMER_USER.email);
  });
});

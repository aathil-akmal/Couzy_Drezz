import '@testing-library/jest-dom/vitest';
import { cleanup } from '@testing-library/react';
import { afterAll, afterEach, beforeAll } from 'vitest';
import { resetAuthSessionForTests } from '../features/auth/session/authSession';
import { resetAuthBootstrapForTests } from '../features/auth/session/authContext';
import { resetCartBadge } from '../features/cart/cartBadge';
import { server } from './mocks/server';

beforeAll(() => {
  server.listen({ onUnhandledFrame: 'error' });
});

afterEach(() => {
  cleanup();
  resetAuthSessionForTests();
  resetAuthBootstrapForTests();
  resetCartBadge();
  server.resetHandlers();
});

afterAll(() => {
  server.close();
});

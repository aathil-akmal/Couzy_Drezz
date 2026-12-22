import { StrictMode, type ReactNode } from 'react';
import { QueryClientProvider } from '@tanstack/react-query';
import { render } from '@testing-library/react';
import { createMemoryRouter, RouterProvider } from 'react-router-dom';
import { routes } from '../app/router';
import { createQueryClient } from '../app/queryClient';
import { AuthProvider } from '../features/auth/session/AuthProvider';

interface RenderAppOptions {
  initialEntry?: string;
  strictMode?: boolean;
}

/**
 * Renders the real route table with in-memory history and the same providers
 * as production, so guard, redirect and interceptor behaviour is exercised
 * end-to-end in jsdom.
 */
export function renderApp({
  initialEntry = '/',
  strictMode = false,
}: RenderAppOptions = {}) {
  const queryClient = createQueryClient({
    queries: { retry: false, staleTime: 0 },
  });
  const router = createMemoryRouter(routes, {
    initialEntries: [initialEntry],
  });
  const tree: ReactNode = (
    <QueryClientProvider client={queryClient}>
      <AuthProvider>
        <RouterProvider router={router} />
      </AuthProvider>
    </QueryClientProvider>
  );
  const view = render(strictMode ? <StrictMode>{tree}</StrictMode> : tree);
  return { ...view, router, queryClient };
}

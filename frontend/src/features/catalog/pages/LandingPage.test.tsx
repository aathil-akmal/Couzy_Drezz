import { QueryClientProvider } from '@tanstack/react-query';
import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { describe, expect, it } from 'vitest';
import { createQueryClient } from '../../../app/queryClient';
import { LandingPage } from './LandingPage';
import { TEST_HEALTH } from '../../../test/mocks/handlers';
import { server } from '../../../test/mocks/server';

function renderLanding() {
  const queryClient = createQueryClient({
    queries: { retry: false, staleTime: 0 },
  });
  return render(
    <QueryClientProvider client={queryClient}>
      <LandingPage />
    </QueryClientProvider>,
  );
}

describe('LandingPage health status', () => {
  it('shows a loading state while the health request is pending', async () => {
    let releaseHealth!: () => void;
    const pending = new Promise<void>((resolve) => {
      releaseHealth = resolve;
    });

    server.use(
      http.get('*/api/v1/health', async () => {
        await pending;
        return HttpResponse.json(TEST_HEALTH);
      }),
    );

    const view = renderLanding();

    expect(screen.getByText(/checking the atelier/i)).toBeInTheDocument();
    expect(screen.queryByText(/service online/i)).not.toBeInTheDocument();

    view.unmount();
    releaseHealth();
  });

  it('shows the health result when the API responds successfully', async () => {
    renderLanding();

    expect(await screen.findByText(/service online/i)).toBeInTheDocument();
    expect(
      screen.getByText(`API ${TEST_HEALTH.status} · v${TEST_HEALTH.version}`),
    ).toBeInTheDocument();
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
  });

  it('shows an error state with retry when the API fails, and recovers on retry', async () => {
    server.use(
      http.get('*/api/v1/health', () =>
        HttpResponse.json(
          {
            type: 'https://couzydrezz.example/problems/service-unavailable',
            title: 'Service unavailable',
            status: 503,
            code: 'SERVICE_UNAVAILABLE',
          },
          { status: 503 },
        ),
      ),
    );

    const user = userEvent.setup();
    renderLanding();

    expect(await screen.findByRole('alert')).toHaveTextContent(
      /briefly out of reach/i,
    );
    expect(screen.queryByText(/service online/i)).not.toBeInTheDocument();

    // The button meets the 44px minimum touch target.
    const retryButton = screen.getByRole('button', { name: /try again/i });
    expect(retryButton).toHaveClass('min-h-touch');

    server.resetHandlers();
    await user.click(retryButton);

    expect(await screen.findByText(/service online/i)).toBeInTheDocument();
  });
});

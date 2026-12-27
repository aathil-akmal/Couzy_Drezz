import { http, HttpResponse } from 'msw';
import { screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import { TEST_HEALTH } from '../../../test/mocks/handlers';
import { server } from '../../../test/mocks/server';
import { renderApp } from '../../../test/renderApp';

function renderLanding() {
  return renderApp({ initialEntry: '/' });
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

    expect(
      await screen.findByText(/checking the atelier/i),
    ).toBeInTheDocument();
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

    expect(
      await screen.findByText(/briefly out of reach/i),
    ).toBeInTheDocument();
    expect(screen.queryByText(/service online/i)).not.toBeInTheDocument();

    // The button meets the 44px minimum touch target.
    const retryButton = screen.getByRole('button', { name: /try again/i });
    expect(retryButton).toHaveClass('min-h-touch');

    server.resetHandlers();
    await user.click(retryButton);

    expect(await screen.findByText(/service online/i)).toBeInTheDocument();
  });
});

describe('Home page storefront content', () => {
  it('renders department links and featured product cards from the catalogue', async () => {
    renderApp({ initialEntry: '/' });

    expect(
      await screen.findByRole('heading', { name: /find your department/i }),
    ).toBeInTheDocument();
    expect(
      await screen.findByRole('link', { name: /shop women/i }),
    ).toHaveAttribute('href', '/category/women');
    expect(screen.getByRole('link', { name: /shop men/i })).toHaveAttribute(
      'href',
      '/category/men',
    );
    expect(screen.getByRole('link', { name: /shop kids/i })).toHaveAttribute(
      'href',
      '/category/kids',
    );

    expect(
      await screen.findByRole('heading', { name: 'Linen Wrap Dress' }),
    ).toBeInTheDocument();
    const productLinks = screen.getAllByRole('link', {
      name: 'Linen Wrap Dress',
    });
    expect(productLinks.length).toBeGreaterThan(0);
    for (const link of productLinks) {
      expect(link).toHaveAttribute('href', '/product/linen-wrap-dress');
    }
    expect(screen.getByText(/in stock/i)).toBeInTheDocument();
  });

  it('submits the header search and navigates to the shop with a q parameter', async () => {
    const user = userEvent.setup();
    const { router } = renderApp({ initialEntry: '/' });

    const search = await screen.findByRole('searchbox', {
      name: /search products/i,
    });
    await user.type(search, 'linen dress');
    await user.click(screen.getByRole('button', { name: 'Search' }));

    expect(router.state.location.pathname).toBe('/shop');
    expect(router.state.location.search).toBe('?q=linen%20dress');
  });

  it('leaves the cart icon unwired and explains checkout arrives in Phase 3', async () => {
    renderApp({ initialEntry: '/' });

    const cart = await screen.findByRole('button', {
      name: /shopping bag/i,
    });
    expect(cart).toBeDisabled();
    expect(cart).toHaveAccessibleName(/phase 3/i);
  });
});

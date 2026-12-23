import { http, HttpResponse } from 'msw';
import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import { getAccessToken } from '../session/authSession';
import { server } from '../../../test/mocks/server';
import { problemResponse } from '../../../test/mocks/handlers';
import {
  ADMIN_SESSION,
  CUSTOMER_PROFILE,
  CUSTOMER_SESSION,
} from '../../../test/fixtures/auth';
import { renderApp } from '../../../test/renderApp';

const password = 'abcd1234';

describe('LoginPage', () => {
  it('shows accessible inline validation errors instead of submitting an empty form', async () => {
    const user = userEvent.setup();
    let loginCalls = 0;
    server.use(
      http.post('*/api/v1/auth/login', () => {
        loginCalls += 1;
        return HttpResponse.json(CUSTOMER_SESSION);
      }),
    );
    renderApp({ initialEntry: '/login' });

    await user.click(await screen.findByRole('button', { name: /sign in/i }));

    expect(await screen.findByText('Email is required.')).toBeInTheDocument();
    expect(screen.getByText('Password is required.')).toBeInTheDocument();
    const email = screen.getByLabelText('Email');
    const passwordInput = screen.getByLabelText('Password');
    expect(email).toHaveAttribute('aria-invalid', 'true');
    expect(email.getAttribute('aria-describedby')).toContain(
      'login-email-error',
    );
    expect(passwordInput).toHaveAttribute('aria-invalid', 'true');
    expect(loginCalls).toBe(0);
  });

  it('validates the email format inline', async () => {
    const user = userEvent.setup();
    renderApp({ initialEntry: '/login' });

    await user.type(await screen.findByLabelText('Email'), 'not-an-email');
    await user.type(screen.getByLabelText('Password'), 'anything');
    await user.click(screen.getByRole('button', { name: /sign in/i }));

    expect(
      await screen.findByText('Enter a valid email address.'),
    ).toBeInTheDocument();
  });

  it('shows the generic invalid-credentials error and stays on login', async () => {
    const user = userEvent.setup();
    server.use(
      http.post('*/api/v1/auth/login', () =>
        problemResponse({
          code: 'INVALID_CREDENTIALS',
          status: 401,
          title: 'Invalid credentials',
          detail: 'The email or password is incorrect.',
        }),
      ),
    );
    const { router } = renderApp({ initialEntry: '/login' });

    await user.type(
      await screen.findByLabelText('Email'),
      'amaya.perera@example.test',
    );
    await user.type(screen.getByLabelText('Password'), 'wrong-password');
    await user.click(screen.getByRole('button', { name: /sign in/i }));

    expect(
      await screen.findByText('The email or password is incorrect.'),
    ).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/login');
    expect(getAccessToken()).toBeNull();
  });

  it('normalises the email, stores the session in memory and follows a sanitised returnTo', async () => {
    const user = userEvent.setup();
    let submittedEmail: string | null = null;
    let submittedPassword: string | null = null;
    server.use(
      http.post('*/api/v1/auth/login', async ({ request }) => {
        const body = (await request.json()) as {
          email: string;
          password: string;
        };
        submittedEmail = body.email;
        submittedPassword = body.password;
        return HttpResponse.json(CUSTOMER_SESSION);
      }),
      http.get('*/api/v1/account/profile', () =>
        HttpResponse.json(CUSTOMER_PROFILE),
      ),
    );
    const { router } = renderApp({
      initialEntry: '/login?returnTo=%2Faccount%2Fprofile%3Ftab%3Ddetails',
    });

    await user.type(
      await screen.findByLabelText('Email'),
      '  Amaya.Perera@Example.Test ',
    );
    await user.type(screen.getByLabelText('Password'), password);
    await user.click(screen.getByRole('button', { name: /sign in/i }));

    expect(
      await screen.findByRole('heading', { name: /your profile/i }),
    ).toBeInTheDocument();
    expect(submittedEmail).toBe('amaya.perera@example.test');
    expect(submittedPassword).toBe(password);
    expect(router.state.location.pathname).toBe('/account/profile');
    expect(router.state.location.search).toBe('?tab=details');
    expect(getAccessToken()).toBe(CUSTOMER_SESSION.accessToken);
    expect(window.localStorage.length).toBe(0);
    expect(window.sessionStorage.length).toBe(0);
  });

  it('rejects an external returnTo and uses the customer fallback', async () => {
    const user = userEvent.setup();
    server.use(
      http.post('*/api/v1/auth/login', () =>
        HttpResponse.json(CUSTOMER_SESSION),
      ),
      http.get('*/api/v1/account/profile', () =>
        HttpResponse.json(CUSTOMER_PROFILE),
      ),
    );
    const { router } = renderApp({
      initialEntry:
        '/login?returnTo=https%3A%2F%2Fevil.example%2Fsteal%3Ftoken%3D1',
    });

    await user.type(
      await screen.findByLabelText('Email'),
      'amaya.perera@example.test',
    );
    await user.type(screen.getByLabelText('Password'), password);
    await user.click(screen.getByRole('button', { name: /sign in/i }));

    expect(
      await screen.findByRole('heading', { name: /your profile/i }),
    ).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/account/profile');
    expect(router.state.location.search).toBe('');
  });

  it('sends an admin without a returnTo to the admin shell', async () => {
    const user = userEvent.setup();
    server.use(
      http.post('*/api/v1/auth/login', () => HttpResponse.json(ADMIN_SESSION)),
    );
    const { router } = renderApp({ initialEntry: '/login' });

    await user.type(
      await screen.findByLabelText('Email'),
      'admin@example.test',
    );
    await user.type(screen.getByLabelText('Password'), password);
    await user.click(screen.getByRole('button', { name: /sign in/i }));

    expect(
      await screen.findByRole('heading', { name: /admin workspace/i }),
    ).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/admin');
  });
});

describe('RegisterPage', () => {
  it('shows inline validation errors for required fields and password and phone rules', async () => {
    const user = userEvent.setup();
    let registerCalls = 0;
    server.use(
      http.post('*/api/v1/auth/register', () => {
        registerCalls += 1;
        return HttpResponse.json(CUSTOMER_SESSION);
      }),
    );
    renderApp({ initialEntry: '/register' });

    await user.click(
      await screen.findByRole('button', { name: /create account/i }),
    );
    expect(
      await screen.findByText('First name is required.'),
    ).toBeInTheDocument();
    expect(screen.getByText('Last name is required.')).toBeInTheDocument();
    expect(screen.getByText('Email is required.')).toBeInTheDocument();
    expect(screen.getByText('Password is required.')).toBeInTheDocument();

    await user.type(screen.getByLabelText('First name'), 'Amaya');
    await user.type(screen.getByLabelText('Last name'), 'Perera');
    await user.type(screen.getByLabelText('Email'), 'amaya@example.test');
    await user.type(screen.getByLabelText('Phone (optional)'), '12345');
    await user.type(screen.getByLabelText('Password'), 'abcdefgh');
    await user.click(screen.getByRole('button', { name: /create account/i }));

    expect(
      await screen.findByText(
        'Password must contain at least one letter and one digit.',
      ),
    ).toBeInTheDocument();
    expect(
      screen.getByText('Phone must be in 07XXXXXXXX or +947XXXXXXXX form.'),
    ).toBeInTheDocument();
    expect(registerCalls).toBe(0);
  });

  it('registers, signs in immediately and normalises the submitted payload', async () => {
    const user = userEvent.setup();
    let payload: Record<string, unknown> | null = null;
    server.use(
      http.post('*/api/v1/auth/register', async ({ request }) => {
        payload = (await request.json()) as Record<string, unknown>;
        return HttpResponse.json(CUSTOMER_SESSION, { status: 201 });
      }),
      http.get('*/api/v1/account/profile', () =>
        HttpResponse.json(CUSTOMER_PROFILE),
      ),
    );
    const { router } = renderApp({ initialEntry: '/register' });

    await user.type(await screen.findByLabelText('First name'), '  Amaya ');
    await user.type(screen.getByLabelText('Last name'), ' Perera ');
    await user.type(
      screen.getByLabelText('Email'),
      '  Amaya.Perera@Example.Test ',
    );
    await user.type(screen.getByLabelText('Password'), 'abcd1234');
    await user.click(screen.getByRole('button', { name: /create account/i }));

    expect(
      await screen.findByRole('heading', { name: /your profile/i }),
    ).toBeInTheDocument();
    expect(payload).toEqual({
      email: 'amaya.perera@example.test',
      password: 'abcd1234',
      firstName: 'Amaya',
      lastName: 'Perera',
    });
    expect(router.state.location.pathname).toBe('/account/profile');
    expect(getAccessToken()).toBe(CUSTOMER_SESSION.accessToken);
  });

  it('shows the generic duplicate-registration error without revealing account details', async () => {
    const user = userEvent.setup();
    server.use(
      http.post('*/api/v1/auth/register', () =>
        problemResponse({
          code: 'REGISTRATION_CONFLICT',
          status: 409,
          title: 'Registration failed',
          detail: 'An account with this email cannot be registered.',
        }),
      ),
    );
    const { router } = renderApp({ initialEntry: '/register' });

    await user.type(await screen.findByLabelText('First name'), 'Amaya');
    await user.type(screen.getByLabelText('Last name'), 'Perera');
    await user.type(screen.getByLabelText('Email'), 'amaya@example.test');
    await user.type(screen.getByLabelText('Password'), 'abcd1234');
    await user.click(screen.getByRole('button', { name: /create account/i }));

    expect(
      await screen.findByText(
        'An account with this email cannot be registered. Try signing in instead.',
      ),
    ).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/register');
    expect(getAccessToken()).toBeNull();
  });
});

describe('ForgotPasswordPage', () => {
  it('validates the email inline', async () => {
    const user = userEvent.setup();
    renderApp({ initialEntry: '/forgot-password' });

    await user.type(await screen.findByLabelText('Email'), 'bad');
    await user.click(screen.getByRole('button', { name: /send reset link/i }));

    expect(
      await screen.findByText('Enter a valid email address.'),
    ).toBeInTheDocument();
  });

  it('always shows the same confirmation after a successful request', async () => {
    const user = userEvent.setup();
    let submittedEmail: string | null = null;
    server.use(
      http.post('*/api/v1/auth/password/forgot', async ({ request }) => {
        const body = (await request.json()) as { email: string };
        submittedEmail = body.email;
        return new HttpResponse(null, { status: 202 });
      }),
    );
    renderApp({ initialEntry: '/forgot-password' });

    await user.type(
      await screen.findByLabelText('Email'),
      '  Amaya.Perera@Example.Test ',
    );
    await user.click(screen.getByRole('button', { name: /send reset link/i }));

    expect(
      await screen.findByText(
        /if an account exists for that email, a reset link is on its way/i,
      ),
    ).toBeInTheDocument();
    expect(submittedEmail).toBe('amaya.perera@example.test');
    expect(screen.queryByLabelText('Email')).not.toBeInTheDocument();
  });

  it('shows a rate-limit error when throttled', async () => {
    const user = userEvent.setup();
    server.use(
      http.post('*/api/v1/auth/password/forgot', () =>
        problemResponse({
          code: 'RATE_LIMITED',
          status: 429,
          title: 'Too many requests',
          detail: 'Too many password reset requests.',
        }),
      ),
    );
    renderApp({ initialEntry: '/forgot-password' });

    await user.type(
      await screen.findByLabelText('Email'),
      'amaya@example.test',
    );
    await user.click(screen.getByRole('button', { name: /send reset link/i }));

    expect(
      await screen.findByText(
        'Too many attempts. Please wait before trying again.',
      ),
    ).toBeInTheDocument();
    expect(screen.getByLabelText('Email')).toBeInTheDocument();
  });
});

describe('ResetPasswordPage', () => {
  it('explains a missing token without showing the form', async () => {
    renderApp({ initialEntry: '/reset-password' });

    expect(
      await screen.findByText(
        /this reset link is missing its token\. request a new link/i,
      ),
    ).toBeInTheDocument();
    expect(screen.queryByLabelText('New password')).not.toBeInTheDocument();
    expect(
      screen.getByRole('link', { name: /request a new reset link/i }),
    ).toHaveAttribute('href', '/forgot-password');
  });

  it('removes the token from the address bar after reading it and still submits it', async () => {
    const user = userEvent.setup();
    let submitted: Record<string, unknown> | null = null;
    server.use(
      http.post('*/api/v1/auth/password/reset', async ({ request }) => {
        submitted = (await request.json()) as Record<string, unknown>;
        return new HttpResponse(null, { status: 204 });
      }),
    );
    const { router } = renderApp({
      initialEntry: '/reset-password?token=address-bar-token&source=email',
    });

    await screen.findByLabelText('New password');
    await waitFor(() =>
      expect(router.state.location.search).toBe('?source=email'),
    );
    expect(router.state.location.search).not.toContain('address-bar-token');

    await user.type(screen.getByLabelText('New password'), 'NewPass123');
    await user.type(
      screen.getByLabelText('Confirm new password'),
      'NewPass123',
    );
    await user.click(screen.getByRole('button', { name: /update password/i }));

    expect(
      await screen.findByText(/your password has been updated/i),
    ).toBeInTheDocument();
    expect(submitted).toEqual({
      token: 'address-bar-token',
      newPassword: 'NewPass123',
    });
    expect(router.state.location.search).toBe('?source=email');
  });

  it('validates matching passwords inline before calling the API', async () => {
    const user = userEvent.setup();
    let resetCalls = 0;
    server.use(
      http.post('*/api/v1/auth/password/reset', () => {
        resetCalls += 1;
        return new HttpResponse(null, { status: 204 });
      }),
    );
    renderApp({ initialEntry: '/reset-password?token=reset-token' });

    await user.type(await screen.findByLabelText('New password'), 'NewPass123');
    await user.type(
      screen.getByLabelText('Confirm new password'),
      'NewPass456',
    );
    await user.click(screen.getByRole('button', { name: /update password/i }));

    expect(
      await screen.findByText('Passwords do not match.'),
    ).toBeInTheDocument();
    expect(resetCalls).toBe(0);
  });

  it('shows the uniform invalid-reset-token message for a rejected token', async () => {
    const user = userEvent.setup();
    let submitted: Record<string, unknown> | null = null;
    server.use(
      http.post('*/api/v1/auth/password/reset', async ({ request }) => {
        submitted = (await request.json()) as Record<string, unknown>;
        return problemResponse({
          code: 'INVALID_RESET_TOKEN',
          status: 400,
          title: 'Invalid reset token',
          detail: 'The reset link is invalid or has expired.',
        });
      }),
    );
    renderApp({ initialEntry: '/reset-password?token=expired-token' });

    await user.type(await screen.findByLabelText('New password'), 'NewPass123');
    await user.type(
      screen.getByLabelText('Confirm new password'),
      'NewPass123',
    );
    await user.click(screen.getByRole('button', { name: /update password/i }));

    expect(
      await screen.findByText(
        'This reset link is invalid or has expired. Request a new link.',
      ),
    ).toBeInTheDocument();
    expect(submitted).toEqual({
      token: 'expired-token',
      newPassword: 'NewPass123',
    });
    expect(screen.queryByLabelText('New password')).not.toBeInTheDocument();
    expect(
      screen.getByRole('link', { name: /request a new reset link/i }),
    ).toHaveAttribute('href', '/forgot-password');
  });

  it('shows a confirmation after a successful reset and never signs in automatically', async () => {
    const user = userEvent.setup();
    let submitted: Record<string, unknown> | null = null;
    server.use(
      http.post('*/api/v1/auth/password/reset', async ({ request }) => {
        submitted = (await request.json()) as Record<string, unknown>;
        return new HttpResponse(null, { status: 204 });
      }),
    );
    renderApp({ initialEntry: '/reset-password?token=valid-token' });

    await user.type(await screen.findByLabelText('New password'), 'NewPass123');
    await user.type(
      screen.getByLabelText('Confirm new password'),
      'NewPass123',
    );
    await user.click(screen.getByRole('button', { name: /update password/i }));

    expect(
      await screen.findByText(/your password has been updated/i),
    ).toBeInTheDocument();
    expect(submitted).toEqual({
      token: 'valid-token',
      newPassword: 'NewPass123',
    });
    expect(
      screen.getByRole('link', { name: /go to sign in/i }),
    ).toHaveAttribute('href', '/login');
    expect(getAccessToken()).toBeNull();
  });
});

import { http, HttpResponse } from 'msw';
import { screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import { getAccessToken } from '../session/authSession';
import { queryKeys } from '../../../lib/queryKeys';
import { server } from '../../../test/mocks/server';
import { problemResponse } from '../../../test/mocks/handlers';
import {
  CUSTOMER_PROFILE,
  CUSTOMER_SESSION,
  CUSTOMER_USER,
  sessionFor,
} from '../../../test/fixtures/auth';
import { renderApp } from '../../../test/renderApp';

function mockAuthenticatedProfile() {
  server.use(
    http.post('*/api/v1/auth/refresh', () =>
      HttpResponse.json(CUSTOMER_SESSION),
    ),
    http.get('*/api/v1/account/profile', () =>
      HttpResponse.json(CUSTOMER_PROFILE),
    ),
  );
}

describe('ProfilePage', () => {
  it('loads the current profile and saves profile changes', async () => {
    const user = userEvent.setup();
    let patchBody: Record<string, unknown> | null = null;
    mockAuthenticatedProfile();
    server.use(
      http.patch('*/api/v1/account/profile', async ({ request }) => {
        patchBody = (await request.json()) as Record<string, unknown>;
        return HttpResponse.json({
          ...CUSTOMER_PROFILE,
          firstName: 'Amaya',
          lastName: 'Perera',
          phone: '0771234567',
        });
      }),
    );

    const { queryClient } = renderApp({ initialEntry: '/account/profile' });

    const firstName = await screen.findByLabelText('First name');
    expect(firstName).toHaveValue('Amaya');
    expect(screen.getByLabelText('Last name')).toHaveValue('Perera');
    expect(screen.getByLabelText('Phone (optional)')).toHaveValue('0712345678');
    expect(screen.getByText(CUSTOMER_PROFILE.email)).toBeInTheDocument();

    await user.clear(screen.getByLabelText('Phone (optional)'));
    await user.type(screen.getByLabelText('Phone (optional)'), '0771234567');
    await user.click(screen.getByRole('button', { name: /save changes/i }));

    expect(
      await screen.findByText('Your profile has been updated.'),
    ).toBeInTheDocument();
    expect(patchBody).toEqual({
      firstName: 'Amaya',
      lastName: 'Perera',
      phone: '0771234567',
    });
    expect(screen.getByLabelText('Phone (optional)')).toHaveValue('0771234567');
    expect(queryClient.getQueryData(queryKeys.accountProfile)).toMatchObject({
      phone: '0771234567',
    });
  });

  it('renders inline validation errors and skips the PATCH when the form is invalid', async () => {
    const user = userEvent.setup();
    let patchCalls = 0;
    mockAuthenticatedProfile();
    server.use(
      http.patch('*/api/v1/account/profile', () => {
        patchCalls += 1;
        return HttpResponse.json(CUSTOMER_PROFILE);
      }),
    );
    renderApp({ initialEntry: '/account/profile' });

    await user.clear(await screen.findByLabelText('First name'));
    await user.clear(screen.getByLabelText('Phone (optional)'));
    await user.type(screen.getByLabelText('Phone (optional)'), '12345');
    await user.click(screen.getByRole('button', { name: /save changes/i }));

    expect(
      await screen.findByText('First name is required.'),
    ).toBeInTheDocument();
    expect(
      screen.getByText('Phone must be in 07XXXXXXXX or +947XXXXXXXX form.'),
    ).toBeInTheDocument();
    expect(patchCalls).toBe(0);
  });

  it('shows an error state with retry when the profile cannot be loaded', async () => {
    const user = userEvent.setup();
    let calls = 0;
    mockAuthenticatedProfile();
    server.use(
      http.get('*/api/v1/account/profile', () => {
        calls += 1;
        if (calls === 1) {
          return problemResponse({
            code: 'INTERNAL_ERROR',
            status: 500,
            title: 'Internal server error',
          });
        }
        return HttpResponse.json(CUSTOMER_PROFILE);
      }),
    );
    renderApp({ initialEntry: '/account/profile' });

    expect(
      await screen.findByText('We couldn’t load your profile.'),
    ).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: /try again/i }));

    expect(await screen.findByLabelText('First name')).toHaveValue('Amaya');
    expect(calls).toBe(2);
  });
});

describe('ChangePasswordPage', () => {
  function mockAuthenticated() {
    server.use(
      http.post('*/api/v1/auth/refresh', () =>
        HttpResponse.json(CUSTOMER_SESSION),
      ),
    );
  }

  it('validates the new password rules and confirmation inline', async () => {
    const user = userEvent.setup();
    let putCalls = 0;
    mockAuthenticated();
    server.use(
      http.put('*/api/v1/account/profile/password', () => {
        putCalls += 1;
        return HttpResponse.json(CUSTOMER_SESSION);
      }),
    );
    renderApp({ initialEntry: '/account/password' });

    await screen.findByRole('heading', { name: /change password/i });
    await user.type(screen.getByLabelText('Current password'), 'OldPass123');
    await user.type(screen.getByLabelText('New password'), 'abcdefgh');
    await user.type(screen.getByLabelText('Confirm new password'), 'abcdefgh');
    await user.click(screen.getByRole('button', { name: /update password/i }));

    expect(
      await screen.findByText(
        'Password must contain at least one letter and one digit.',
      ),
    ).toBeInTheDocument();
    expect(putCalls).toBe(0);

    await user.clear(screen.getByLabelText('New password'));
    await user.type(screen.getByLabelText('New password'), 'NewPass123');
    await user.clear(screen.getByLabelText('Confirm new password'));
    await user.type(
      screen.getByLabelText('Confirm new password'),
      'NewPass456',
    );
    await user.click(screen.getByRole('button', { name: /update password/i }));

    expect(
      await screen.findByText('Passwords do not match.'),
    ).toBeInTheDocument();
    expect(putCalls).toBe(0);
  });

  it('maps a wrong current password server field error onto the field', async () => {
    const user = userEvent.setup();
    mockAuthenticated();
    server.use(
      http.put('*/api/v1/account/profile/password', () =>
        problemResponse({
          code: 'VALIDATION_FAILED',
          status: 400,
          title: 'Validation failed',
          detail: 'One or more fields are invalid.',
          fieldErrors: [
            {
              field: 'currentPassword',
              message: 'Current password is incorrect.',
            },
          ],
        }),
      ),
    );
    renderApp({ initialEntry: '/account/password' });

    await screen.findByRole('heading', { name: /change password/i });
    await user.type(screen.getByLabelText('Current password'), 'WrongPass123');
    await user.type(screen.getByLabelText('New password'), 'NewPass123');
    await user.type(
      screen.getByLabelText('Confirm new password'),
      'NewPass123',
    );
    await user.click(screen.getByRole('button', { name: /update password/i }));

    expect(
      await screen.findByText('Current password is incorrect.'),
    ).toBeInTheDocument();
    const current = screen.getByLabelText('Current password');
    expect(current).toHaveAttribute('aria-invalid', 'true');
    expect(getAccessToken()).toBe(CUSTOMER_SESSION.accessToken);
  });

  it('stores the fresh session returned after a successful password change', async () => {
    const user = userEvent.setup();
    let putBody: Record<string, unknown> | null = null;
    const freshSession = sessionFor(
      CUSTOMER_USER,
      'fresh-token-from-password-change',
    );
    mockAuthenticated();
    server.use(
      http.put('*/api/v1/account/profile/password', async ({ request }) => {
        putBody = (await request.json()) as Record<string, unknown>;
        return HttpResponse.json(freshSession);
      }),
    );
    renderApp({ initialEntry: '/account/password' });

    await screen.findByRole('heading', { name: /change password/i });
    await user.type(screen.getByLabelText('Current password'), 'OldPass123');
    await user.type(screen.getByLabelText('New password'), 'NewPass123');
    await user.type(
      screen.getByLabelText('Confirm new password'),
      'NewPass123',
    );
    await user.click(screen.getByRole('button', { name: /update password/i }));

    expect(
      await screen.findByText(/your password has been changed/i),
    ).toBeInTheDocument();
    expect(putBody).toEqual({
      currentPassword: 'OldPass123',
      newPassword: 'NewPass123',
    });
    expect(getAccessToken()).toBe('fresh-token-from-password-change');
    expect(screen.getByLabelText('Current password')).toHaveValue('');
    expect(screen.getByLabelText('New password')).toHaveValue('');
    expect(screen.getByLabelText('Confirm new password')).toHaveValue('');
    expect(
      screen.getByRole('button', { name: /update password/i }),
    ).toBeEnabled();
  });
});

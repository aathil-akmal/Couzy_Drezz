import { http, HttpResponse } from 'msw';
import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import { CUSTOMER_SESSION } from '../../../test/fixtures/auth';
import {
  TEST_ADDRESSES,
  TEST_ADDRESS_HOME,
  TEST_ADDRESS_WORK,
} from '../../../test/fixtures/orders';
import { server } from '../../../test/mocks/server';
import { renderApp } from '../../../test/renderApp';

function mockAuthenticated() {
  server.use(
    http.post('*/api/v1/auth/refresh', () =>
      HttpResponse.json(CUSTOMER_SESSION),
    ),
  );
}

describe('AddressBookPage', () => {
  it('validates Sri Lankan fields inline and creates an address with country LK', async () => {
    const user = userEvent.setup();
    let postBody: Record<string, unknown> | null = null;
    let postCalls = 0;
    mockAuthenticated();
    server.use(
      http.get('*/api/v1/account/addresses', () =>
        HttpResponse.json(TEST_ADDRESSES),
      ),
      http.post('*/api/v1/account/addresses', async ({ request }) => {
        postCalls += 1;
        postBody = (await request.json()) as Record<string, unknown>;
        return HttpResponse.json(
          {
            ...TEST_ADDRESS_HOME,
            id: 103,
            label: null,
            recipientName: 'Nimali Perera',
            phone: '+94771234567',
            line1: '12 Temple Road',
            province: 'Central',
            district: 'Kandy',
            city: 'Kandy',
            postalCode: '20000',
            isDefaultShipping: false,
            isDefaultBilling: false,
          },
          { status: 201 },
        );
      }),
    );
    renderApp({ initialEntry: '/account/addresses' });

    expect(
      await screen.findByRole('heading', { name: 'Address book' }),
    ).toBeInTheDocument();
    expect(await screen.findByText('Home')).toBeInTheDocument();
    expect(screen.getByText('Default shipping')).toBeInTheDocument();
    expect(screen.getByText('Default billing')).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Add address' }));

    await user.type(screen.getByLabelText('Recipient name'), 'Nimali Perera');
    await user.type(screen.getByLabelText('Phone'), '12345');
    await user.type(screen.getByLabelText('Address line 1'), '12 Temple Road');
    await user.selectOptions(screen.getByLabelText('Province'), 'Central');
    expect(
      within(screen.getByLabelText('District')).getByRole('option', {
        name: 'Kandy',
      }),
    ).toBeInTheDocument();
    expect(
      within(screen.getByLabelText('District')).queryByRole('option', {
        name: 'Colombo',
      }),
    ).toBeNull();
    await user.selectOptions(screen.getByLabelText('District'), 'Kandy');
    await user.type(screen.getByLabelText('City'), 'Kandy');
    await user.type(screen.getByLabelText('Postal code'), '200');
    await user.click(screen.getByRole('button', { name: 'Save address' }));

    expect(
      await screen.findByText(
        'Phone must be in 07XXXXXXXX or +947XXXXXXXX form.',
      ),
    ).toBeInTheDocument();
    expect(
      screen.getByText('Postal code must be exactly five digits.'),
    ).toBeInTheDocument();
    expect(postCalls).toBe(0);

    await user.clear(screen.getByLabelText('Phone'));
    await user.type(screen.getByLabelText('Phone'), '0771234567');
    await user.clear(screen.getByLabelText('Postal code'));
    await user.type(screen.getByLabelText('Postal code'), '20000');
    await user.click(screen.getByRole('button', { name: 'Save address' }));

    expect(
      await screen.findByText('Address added to your address book.'),
    ).toBeInTheDocument();
    expect(postBody).toEqual({
      label: null,
      recipientName: 'Nimali Perera',
      phone: '0771234567',
      line1: '12 Temple Road',
      line2: null,
      province: 'Central',
      district: 'Kandy',
      city: 'Kandy',
      postalCode: '20000',
      countryCode: 'LK',
      isDefaultShipping: false,
      isDefaultBilling: false,
    });
  });

  it('edits an address, changes default shipping and deletes with confirmation', async () => {
    const user = userEvent.setup();
    let putBody: Record<string, unknown> | null = null;
    let defaultBody: Record<string, unknown> | null = null;
    const deletedPaths: string[] = [];

    mockAuthenticated();
    server.use(
      http.get('*/api/v1/account/addresses', () =>
        HttpResponse.json(TEST_ADDRESSES),
      ),
      http.put('*/api/v1/account/addresses/:id', async ({ request }) => {
        putBody = (await request.json()) as Record<string, unknown>;
        return HttpResponse.json({
          ...TEST_ADDRESS_WORK,
          city: 'Galle',
          province: 'Southern',
          district: 'Galle',
          postalCode: '80000',
        });
      }),
      http.post(
        '*/api/v1/account/addresses/:id/set-default',
        async ({ request }) => {
          defaultBody = (await request.json()) as Record<string, unknown>;
          return HttpResponse.json({
            ...TEST_ADDRESS_WORK,
            isDefaultShipping: true,
          });
        },
      ),
      http.delete('*/api/v1/account/addresses/:id', ({ request }) => {
        deletedPaths.push(new URL(request.url).pathname);
        return new HttpResponse(null, { status: 204 });
      }),
    );
    renderApp({ initialEntry: '/account/addresses' });

    expect(await screen.findByText('Work')).toBeInTheDocument();
    const workItem = screen.getByText('Work').closest('li');
    expect(workItem).not.toBeNull();
    if (!workItem) {
      return;
    }

    await user.click(within(workItem).getByRole('button', { name: 'Edit' }));
    expect(
      await screen.findByRole('heading', { name: 'Edit address' }),
    ).toBeInTheDocument();
    await user.clear(screen.getByLabelText('City'));
    await user.type(screen.getByLabelText('City'), 'Galle');
    await user.selectOptions(screen.getByLabelText('Province'), 'Southern');
    await user.selectOptions(screen.getByLabelText('District'), 'Galle');
    await user.clear(screen.getByLabelText('Postal code'));
    await user.type(screen.getByLabelText('Postal code'), '80000');
    await user.click(screen.getByRole('button', { name: 'Update address' }));

    expect(await screen.findByText('Address updated.')).toBeInTheDocument();
    expect(putBody).toMatchObject({
      city: 'Galle',
      province: 'Southern',
      district: 'Galle',
      postalCode: '80000',
      countryCode: 'LK',
    });

    await user.click(
      within(workItem).getByRole('button', {
        name: 'Make default shipping',
      }),
    );
    expect(
      await screen.findByText('Default shipping address updated.'),
    ).toBeInTheDocument();
    expect(defaultBody).toEqual({ type: 'SHIPPING' });

    await user.click(within(workItem).getByRole('button', { name: 'Delete' }));
    await user.click(
      within(workItem).getByRole('button', { name: 'Confirm delete' }),
    );
    expect(
      await screen.findByText(
        'Address removed. Past orders keep their saved address.',
      ),
    ).toBeInTheDocument();
    await waitFor(() => {
      expect(deletedPaths).toEqual(['/api/v1/account/addresses/102']);
    });
  });

  it('maps a server field error onto the phone field', async () => {
    const user = userEvent.setup();
    mockAuthenticated();
    server.use(
      http.get('*/api/v1/account/addresses', () => HttpResponse.json([])),
      http.post('*/api/v1/account/addresses', () =>
        HttpResponse.json(
          {
            type: 'https://couzydrezz.example/problems/validation-failed',
            title: 'Validation failed',
            status: 400,
            detail: 'One or more fields are invalid.',
            instance: '/api/v1/account/addresses',
            code: 'VALIDATION_FAILED',
            fieldErrors: [
              {
                field: 'phone',
                message: 'Phone is reserved by the server.',
              },
            ],
          },
          {
            status: 400,
            headers: { 'Content-Type': 'application/problem+json' },
          },
        ),
      ),
    );
    renderApp({ initialEntry: '/account/addresses' });

    expect(
      await screen.findByText('No addresses saved yet'),
    ).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Add address' }));
    await user.type(screen.getByLabelText('Recipient name'), 'Nimali Perera');
    await user.type(screen.getByLabelText('Phone'), '0771234567');
    await user.type(screen.getByLabelText('Address line 1'), '12 Temple Road');
    await user.selectOptions(screen.getByLabelText('District'), 'Colombo');
    await user.type(screen.getByLabelText('City'), 'Colombo');
    await user.type(screen.getByLabelText('Postal code'), '00100');
    await user.click(screen.getByRole('button', { name: 'Save address' }));

    expect(
      await screen.findByText('Phone is reserved by the server.'),
    ).toBeInTheDocument();
  });
});

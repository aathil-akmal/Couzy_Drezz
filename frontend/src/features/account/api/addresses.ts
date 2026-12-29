import { httpClient } from '../../../lib/axios';
import type { Address, AddressInput, DefaultAddressType } from '../model/types';

/** Feature-owned address book API calls (Section 7.3). Ownership is 404. */

export async function fetchAddresses(signal?: AbortSignal): Promise<Address[]> {
  const { data } = await httpClient.get<Address[]>('/account/addresses', {
    signal,
  });
  return data;
}

export async function createAddress(input: AddressInput): Promise<Address> {
  const { data } = await httpClient.post<Address>('/account/addresses', input);
  return data;
}

export async function updateAddress(
  id: number,
  input: AddressInput,
): Promise<Address> {
  const { data } = await httpClient.put<Address>(
    `/account/addresses/${id}`,
    input,
  );
  return data;
}

export async function deleteAddress(id: number): Promise<void> {
  await httpClient.delete(`/account/addresses/${id}`);
}

export async function setDefaultAddress(
  id: number,
  type: DefaultAddressType,
): Promise<Address> {
  const { data } = await httpClient.post<Address>(
    `/account/addresses/${id}/set-default`,
    { type },
  );
  return data;
}

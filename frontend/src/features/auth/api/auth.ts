import {
  cookieTransport,
  httpClient,
  TRUSTED_HEADERS,
} from '../../../lib/axios';
import type { AuthResponse, Profile } from '../model/types';

export interface RegisterInput {
  email: string;
  password: string;
  firstName: string;
  lastName: string;
  phone?: string;
}

export interface LoginInput {
  email: string;
  password: string;
}

export interface ForgotPasswordInput {
  email: string;
}

export interface ResetPasswordInput {
  token: string;
  newPassword: string;
}

export interface UpdateProfileInput {
  firstName?: string;
  lastName?: string;
  phone?: string;
}

export interface ChangePasswordInput {
  currentPassword: string;
  newPassword: string;
}

export async function registerAccount(
  input: RegisterInput,
): Promise<AuthResponse> {
  const payload: RegisterInput = {
    email: input.email.trim().toLowerCase(),
    password: input.password,
    firstName: input.firstName.trim(),
    lastName: input.lastName.trim(),
    ...(input.phone?.trim() ? { phone: input.phone.trim() } : {}),
  };
  const { data } = await httpClient.post<AuthResponse>(
    '/auth/register',
    payload,
    { skipAuthRefresh: true },
  );
  return data;
}

export async function loginAccount(input: LoginInput): Promise<AuthResponse> {
  const { data } = await httpClient.post<AuthResponse>(
    '/auth/login',
    {
      email: input.email.trim().toLowerCase(),
      password: input.password,
    },
    { skipAuthRefresh: true },
  );
  return data;
}

export async function logoutAccount(): Promise<void> {
  await cookieTransport.post('/auth/logout', null, {
    headers: TRUSTED_HEADERS,
    skipAuthRefresh: true,
  });
}

export async function requestPasswordReset(
  input: ForgotPasswordInput,
): Promise<void> {
  await httpClient.post(
    '/auth/password/forgot',
    { email: input.email.trim().toLowerCase() },
    { skipAuthRefresh: true },
  );
}

export async function resetPassword(input: ResetPasswordInput): Promise<void> {
  await httpClient.post(
    '/auth/password/reset',
    { token: input.token, newPassword: input.newPassword },
    { skipAuthRefresh: true },
  );
}

export async function fetchProfile(signal?: AbortSignal): Promise<Profile> {
  const { data } = await httpClient.get<Profile>('/account/profile', {
    signal,
  });
  return data;
}

export async function updateProfile(
  input: UpdateProfileInput,
): Promise<Profile> {
  const payload: UpdateProfileInput = {};
  if (input.firstName !== undefined) {
    payload.firstName = input.firstName.trim();
  }
  if (input.lastName !== undefined) {
    payload.lastName = input.lastName.trim();
  }
  if (input.phone !== undefined) {
    payload.phone = input.phone.trim();
  }
  const { data } = await httpClient.patch<Profile>('/account/profile', payload);
  return data;
}

export async function changePassword(
  input: ChangePasswordInput,
): Promise<AuthResponse> {
  const { data } = await httpClient.put<AuthResponse>(
    '/account/profile/password',
    input,
  );
  return data;
}

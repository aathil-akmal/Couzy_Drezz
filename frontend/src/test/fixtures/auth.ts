import type {
  AuthResponse,
  AuthUser,
  Profile,
} from '../../features/auth/model/types';

export const CUSTOMER_USER: AuthUser = {
  id: 42,
  email: 'amaya.perera@example.test',
  firstName: 'Amaya',
  lastName: 'Perera',
  roles: ['CUSTOMER'],
};

export const ADMIN_USER: AuthUser = {
  id: 7,
  email: 'admin@example.test',
  firstName: 'Nimal',
  lastName: 'Silva',
  roles: ['ADMIN'],
};

export const CUSTOMER_PROFILE: Profile = {
  id: CUSTOMER_USER.id,
  email: CUSTOMER_USER.email,
  firstName: 'Amaya',
  lastName: 'Perera',
  phone: '0712345678',
  roles: ['CUSTOMER'],
  createdAt: '2026-12-22T08:15:30Z',
};

export function sessionFor(
  user: AuthUser,
  accessToken = 'access-token-from-server',
  expiresIn = 900,
): AuthResponse {
  return { accessToken, expiresIn, user };
}

export const CUSTOMER_SESSION = sessionFor(CUSTOMER_USER);
export const ADMIN_SESSION = sessionFor(ADMIN_USER);

export const ROLE_CUSTOMER = 'CUSTOMER';
export const ROLE_ADMIN = 'ADMIN';

export interface AuthUser {
  id: number;
  email: string;
  firstName: string;
  lastName: string;
  roles: string[];
}

export interface AuthResponse {
  accessToken: string;
  expiresIn: number;
  user: AuthUser;
}

export interface Profile {
  id: number;
  email: string;
  firstName: string;
  lastName: string;
  phone: string | null;
  roles: string[];
  createdAt: string;
}

export const hasRole = (user: AuthUser | null, role: string): boolean =>
  user?.roles.includes(role) ?? false;

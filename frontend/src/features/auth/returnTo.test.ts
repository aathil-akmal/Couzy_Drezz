import { describe, expect, it } from 'vitest';
import {
  isProtectedPath,
  loginPathWithReturnTo,
  sanitizeReturnTo,
} from './returnTo';

describe('sanitizeReturnTo', () => {
  it.each([
    '/account/profile',
    '/account/password',
    '/account/profile?tab=details',
    '/admin',
    '/cart',
    '/checkout/summary?step=2',
    '/checkout/result?order=CD-20261228-ABCD1234',
    '/fake-gateway?order=CD-20261228-ABCD1234&payment=FAKE-1',
    '/product/linen-wrap-dress',
    '/',
  ])('keeps allowlisted internal path %s', (value) => {
    expect(sanitizeReturnTo(value)).toBe(value);
  });

  it.each([
    'https://evil.example/steal',
    'http://evil.example',
    '//evil.example/steal',
    '///evil.example',
    '/\\evil.example',
    '/%2F%2Fevil.example',
    '/%5Cevil.example',
    'javascript:alert(1)',
    'data:text/html,<script>alert(1)</script>',
    '/login',
    '/register',
    '/forgot-password',
    '/evil',
    'account/profile',
    '',
    null,
    undefined,
    '/%E0%A4%A',
    `/account/profile\nSet-Cookie: x=1`,
    `/account/${'a'.repeat(600)}`,
  ])('rejects unsafe or non-allowlisted value %s', (value) => {
    expect(sanitizeReturnTo(value)).toBe('/');
  });

  it('uses the caller fallback for rejected values', () => {
    expect(sanitizeReturnTo('https://evil.example', '/account/profile')).toBe(
      '/account/profile',
    );
  });

  it('builds login redirects with an encoded sanitised returnTo', () => {
    expect(loginPathWithReturnTo('/account/profile', '?tab=details')).toBe(
      '/login?returnTo=%2Faccount%2Fprofile%3Ftab%3Ddetails',
    );
    expect(loginPathWithReturnTo('/evil', '')).toBe('/login');
    expect(loginPathWithReturnTo('//evil.example', '')).toBe('/login');
  });

  it('classifies protected path prefixes', () => {
    expect(isProtectedPath('/account/profile')).toBe(true);
    expect(isProtectedPath('/admin')).toBe(true);
    expect(isProtectedPath('/cart')).toBe(true);
    expect(isProtectedPath('/checkout/summary')).toBe(true);
    expect(isProtectedPath('/fake-gateway')).toBe(true);
    expect(isProtectedPath('/product/linen-wrap-dress')).toBe(false);
    expect(isProtectedPath('/login')).toBe(false);
    expect(isProtectedPath('/')).toBe(false);
  });
});

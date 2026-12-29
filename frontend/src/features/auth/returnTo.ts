const PROTECTED_PREFIXES = [
  '/account',
  '/admin',
  '/cart',
  '/checkout',
  '/fake-gateway',
];
const RETURN_TO_PREFIXES = [...PROTECTED_PREFIXES, '/product'];
const INTERNAL_ORIGIN = 'https://couzy.internal';

/**
 * Validates a returnTo value against the internal allowlist so login and
 * session-expiry redirects can never become open redirects.
 */
export function sanitizeReturnTo(
  raw: string | null | undefined,
  fallback = '/',
): string {
  if (typeof raw !== 'string' || raw.length === 0 || raw.length > 512) {
    return fallback;
  }

  let decoded: string;
  try {
    decoded = decodeURIComponent(raw);
  } catch {
    return fallback;
  }

  // Reject control characters, backslashes and protocol-relative targets.
  // eslint-disable-next-line no-control-regex
  if (/[\u0000-\u001f\u007f\\]/.test(decoded)) {
    return fallback;
  }
  if (!decoded.startsWith('/') || decoded.startsWith('//')) {
    return fallback;
  }
  if (decoded.includes('://')) {
    return fallback;
  }

  let url: URL;
  try {
    url = new URL(decoded, INTERNAL_ORIGIN);
  } catch {
    return fallback;
  }
  if (url.origin !== INTERNAL_ORIGIN) {
    return fallback;
  }

  const { pathname } = url;
  const allowed =
    pathname === '/' ||
    RETURN_TO_PREFIXES.some(
      (prefix) => pathname === prefix || pathname.startsWith(`${prefix}/`),
    );
  if (!allowed) {
    return fallback;
  }

  return `${pathname}${url.search}`;
}

export function isProtectedPath(pathname: string): boolean {
  return PROTECTED_PREFIXES.some(
    (prefix) => pathname === prefix || pathname.startsWith(`${prefix}/`),
  );
}

export function loginPathWithReturnTo(pathname: string, search = ''): string {
  const safe = sanitizeReturnTo(`${pathname}${search}`, '/');
  return safe === '/'
    ? '/login'
    : `/login?returnTo=${encodeURIComponent(safe)}`;
}

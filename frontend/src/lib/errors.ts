export interface FieldViolation {
  field: string;
  message: string;
}

/** RFC 7807 problem document with the API's stable machine `code`. */
export interface ApiProblem {
  type: string;
  title: string;
  status: number;
  detail?: string;
  instance?: string;
  code: string;
  fieldErrors?: FieldViolation[];
}

export function isApiProblem(value: unknown): value is ApiProblem {
  if (typeof value !== 'object' || value === null) {
    return false;
  }
  const candidate = value as Record<string, unknown>;
  return (
    typeof candidate['code'] === 'string' &&
    typeof candidate['status'] === 'number' &&
    typeof candidate['title'] === 'string'
  );
}

/** Extracts the API problem from an Axios failure, if the server sent one. */
export function problemFromError(error: unknown): ApiProblem | null {
  if (typeof error !== 'object' || error === null) {
    return null;
  }
  const response = (error as { response?: { data?: unknown } }).response;
  if (response !== undefined && isApiProblem(response.data)) {
    return response.data;
  }
  return null;
}

export function retryAfterSeconds(error: unknown): number | null {
  if (typeof error !== 'object' || error === null) {
    return null;
  }
  const response = (
    error as { response?: { headers?: Record<string, unknown> } }
  ).response;
  const raw = response?.headers?.['retry-after'];
  if (typeof raw !== 'string' && typeof raw !== 'number') {
    return null;
  }
  const parsed = Number(raw);
  return Number.isFinite(parsed) && parsed > 0 ? Math.ceil(parsed) : null;
}

export const GENERIC_ERROR_MESSAGE = 'Something went wrong. Please try again.';

export function messageForProblem(
  problem: ApiProblem | null,
  fallback = GENERIC_ERROR_MESSAGE,
): string {
  if (problem === null) {
    return fallback;
  }
  switch (problem.code) {
    case 'INVALID_CREDENTIALS':
      return 'The email or password is incorrect.';
    case 'ACCOUNT_DISABLED':
      return 'This account is disabled. Please contact support.';
    case 'REGISTRATION_CONFLICT':
      return 'An account with this email cannot be registered. Try signing in instead.';
    case 'INVALID_RESET_TOKEN':
      return 'This reset link is invalid or has expired. Request a new link.';
    case 'RATE_LIMITED':
      return 'Too many attempts. Please wait before trying again.';
    case 'FORBIDDEN':
      return 'You do not have permission to do that.';
    case 'VALIDATION_FAILED':
      return problem.detail ?? 'Please check the highlighted fields.';
    default:
      return problem.detail ?? fallback;
  }
}

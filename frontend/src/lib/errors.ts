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
    case 'PRODUCT_NOT_FOUND':
      return 'This piece is no longer available.';
    case 'RESOURCE_NOT_FOUND':
      return 'We couldn’t find what you were looking for.';
    case 'SLUG_TAKEN':
      return 'That slug is already in use.';
    case 'SIZE_CODE_TAKEN':
      return 'That size code is already in use.';
    case 'CATEGORY_CYCLE':
      return 'A category cannot be moved inside itself or one of its descendants.';
    case 'SKU_TAKEN':
      return 'That SKU is already assigned to another variant.';
    case 'STALE_RESOURCE':
      return 'This was changed elsewhere. Reload the latest version and try again.';
    case 'PRODUCT_NOT_PUBLISHABLE':
      return 'Publishing requires at least one active variant and a primary image.';
    case 'RESOURCE_IN_USE':
      return problem.detail ?? 'This item is in use and cannot be removed.';
    case 'INVENTORY_BELOW_RESERVED':
      return 'Stock cannot be adjusted below the quantity reserved.';
    case 'FILE_TOO_LARGE':
      return 'The image is larger than the 5 MB limit.';
    case 'UNSUPPORTED_MEDIA_TYPE':
      return 'Only JPEG, PNG or WebP images are accepted.';
    case 'INSUFFICIENT_STOCK':
      return problem.detail ?? 'There is not enough stock for this item.';
    case 'CART_EMPTY':
      return 'Your bag is empty. Add a piece before checking out.';
    case 'IDEMPOTENCY_KEY_REUSED':
      return (
        problem.detail ??
        'This checkout attempt was already used with different details. Please review your bag and try again.'
      );
    case 'INVALID_STATE_TRANSITION':
      return problem.detail ?? 'This order can no longer be changed.';
    case 'ORDER_NOT_PAYABLE':
      return (
        problem.detail ??
        'This order can no longer be paid online. Place a new order instead.'
      );
    case 'TOO_MANY_OPEN_COD_ORDERS':
      return (
        problem.detail ??
        'You can have at most three open cash-on-delivery orders at a time.'
      );
    case 'PAYMENT_PROVIDER_ERROR':
      return 'The payment provider could not start your payment. Please try again.';
    case 'INVALID_SIGNATURE':
      return 'The payment notification could not be verified.';
    default:
      return problem.detail ?? fallback;
  }
}

/** Copies API fieldErrors into a simple field-to-message map. */
export function fieldErrorMap(
  problem: ApiProblem | null,
): Record<string, string> {
  const map: Record<string, string> = {};
  for (const violation of problem?.fieldErrors ?? []) {
    map[violation.field] = violation.message;
  }
  return map;
}

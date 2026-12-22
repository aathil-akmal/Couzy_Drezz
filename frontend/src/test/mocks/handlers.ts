import { http, HttpResponse } from 'msw';
import type { ApiProblem } from '../../lib/errors';

export const TEST_HEALTH = {
  status: 'UP',
  version: '0.1.0-SNAPSHOT',
} as const;

export function problemResponse(
  overrides: Partial<ApiProblem> &
    Pick<ApiProblem, 'code' | 'status' | 'title'>,
) {
  const problem: ApiProblem = {
    type: `https://couzydrezz.example/problems/${overrides.code.toLowerCase().replace(/_/g, '-')}`,
    ...overrides,
  };
  return HttpResponse.json(problem, {
    status: problem.status,
    headers: { 'Content-Type': 'application/problem+json' },
  });
}

export const handlers = [
  http.get('*/api/v1/health', () => HttpResponse.json(TEST_HEALTH)),
  http.post('*/api/v1/auth/refresh', () =>
    problemResponse({
      code: 'INVALID_TOKEN',
      status: 401,
      title: 'Invalid token',
      detail: 'The session is not valid.',
    }),
  ),
];

import { http, HttpResponse } from 'msw';

export const TEST_HEALTH = {
  status: 'UP',
  version: '0.1.0-SNAPSHOT',
} as const;

export const handlers = [
  http.get('*/api/v1/health', () => HttpResponse.json(TEST_HEALTH)),
];

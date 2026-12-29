import { http, HttpResponse } from 'msw';
import type { ApiProblem } from '../../lib/errors';
import type {
  CategoryDetailResponse,
  CategoryTreeNode,
} from '../../features/catalog/model/types';
import {
  ADMIN_CATEGORIES,
  ADMIN_COLORS,
  ADMIN_PRODUCT_DETAIL,
  ADMIN_PRODUCT_SUMMARIES,
  ADMIN_SIZES,
  TEST_CATEGORIES,
  TEST_FILTERS,
  TEST_INVENTORY,
  TEST_MOVEMENTS,
  TEST_PRODUCT_CARDS,
  TEST_PRODUCT_DETAIL,
  pageOf,
} from '../fixtures/catalog';
import { TEST_ADDRESSES, TEST_CART_EMPTY } from '../fixtures/orders';

export const TEST_HEALTH = {
  status: 'UP',
  version: '0.1.0-SNAPSHOT',
} as const;

export const TEST_PAYMENT_CONFIG = {
  fakeGatewayEnabled: true,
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

function findCategory(
  nodes: CategoryTreeNode[],
  slug: string,
  trail: { id: number; name: string; slug: string }[] = [],
): {
  node: CategoryTreeNode;
  breadcrumb: { id: number; name: string; slug: string }[];
} | null {
  for (const node of nodes) {
    const nextTrail = [
      ...trail,
      { id: node.id, name: node.name, slug: node.slug },
    ];
    if (node.slug === slug) {
      return { node, breadcrumb: nextTrail };
    }
    const child = findCategory(node.children, slug, nextTrail);
    if (child) {
      return child;
    }
  }
  return null;
}

function categoryDetail(slug: string) {
  const found = findCategory(TEST_CATEGORIES, slug);
  if (!found) {
    return problemResponse({
      code: 'RESOURCE_NOT_FOUND',
      status: 404,
      title: 'Resource not found',
      detail: 'Category not found.',
    });
  }
  const detail: CategoryDetailResponse = {
    id: found.node.id,
    name: found.node.name,
    slug: found.node.slug,
    description: found.node.description,
    imageUrl: found.node.imageUrl,
    displayOrder: found.node.displayOrder,
    isActive: found.node.isActive,
    breadcrumb: found.breadcrumb,
    children: found.node.children,
  };
  return HttpResponse.json(detail);
}

export const handlers = [
  http.get('*/api/v1/health', () => HttpResponse.json(TEST_HEALTH)),
  http.get('*/api/v1/payments/config', () =>
    HttpResponse.json(TEST_PAYMENT_CONFIG),
  ),
  http.post('*/api/v1/auth/refresh', () =>
    problemResponse({
      code: 'INVALID_TOKEN',
      status: 401,
      title: 'Invalid token',
      detail: 'The session is not valid.',
    }),
  ),
  http.get('*/api/v1/categories', () => HttpResponse.json(TEST_CATEGORIES)),
  http.get('*/api/v1/categories/:slug', ({ params }) =>
    categoryDetail(String(params['slug'])),
  ),
  http.get('*/api/v1/catalog/filters', () => HttpResponse.json(TEST_FILTERS)),
  http.get('*/api/v1/cart', () => HttpResponse.json(TEST_CART_EMPTY)),
  http.get('*/api/v1/account/addresses', () =>
    HttpResponse.json(TEST_ADDRESSES),
  ),
  http.get('*/api/v1/products', () =>
    HttpResponse.json(pageOf(TEST_PRODUCT_CARDS)),
  ),
  http.get('*/api/v1/products/:slug', ({ params }) => {
    if (params['slug'] === TEST_PRODUCT_DETAIL.slug) {
      return HttpResponse.json(TEST_PRODUCT_DETAIL);
    }
    return problemResponse({
      code: 'PRODUCT_NOT_FOUND',
      status: 404,
      title: 'Product not found',
      detail: 'This product is not available.',
    });
  }),
  http.get('*/api/v1/admin/categories', () =>
    HttpResponse.json(ADMIN_CATEGORIES),
  ),
  http.get('*/api/v1/admin/colors', () => HttpResponse.json(ADMIN_COLORS)),
  http.get('*/api/v1/admin/sizes', () => HttpResponse.json(ADMIN_SIZES)),
  http.get('*/api/v1/admin/products', () =>
    HttpResponse.json(pageOf(ADMIN_PRODUCT_SUMMARIES)),
  ),
  http.get('*/api/v1/admin/products/:id', ({ params }) => {
    if (params['id'] === String(ADMIN_PRODUCT_DETAIL.id)) {
      return HttpResponse.json(ADMIN_PRODUCT_DETAIL);
    }
    return problemResponse({
      code: 'RESOURCE_NOT_FOUND',
      status: 404,
      title: 'Resource not found',
      detail: 'Product not found.',
    });
  }),
  http.get('*/api/v1/admin/inventory', () =>
    HttpResponse.json(pageOf(TEST_INVENTORY)),
  ),
  http.get('*/api/v1/admin/inventory/:variantId/movements', () =>
    HttpResponse.json(pageOf(TEST_MOVEMENTS)),
  ),
];

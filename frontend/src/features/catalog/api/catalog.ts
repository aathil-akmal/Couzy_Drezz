import { httpClient } from '../../../lib/axios';
import type {
  CatalogFiltersResponse,
  CategoryDetailResponse,
  CategoryTreeNode,
  PageResponse,
  ProductCardResponse,
  ProductDetailResponse,
  ProductListParams,
} from '../model/types';

/** Feature-owned public catalogue calls (Section 7.4). */

export async function fetchCategories(
  signal?: AbortSignal,
): Promise<CategoryTreeNode[]> {
  const { data } = await httpClient.get<CategoryTreeNode[]>('/categories', {
    signal,
  });
  return data;
}

export async function fetchCategory(
  slug: string,
  signal?: AbortSignal,
): Promise<CategoryDetailResponse> {
  const { data } = await httpClient.get<CategoryDetailResponse>(
    `/categories/${encodeURIComponent(slug)}`,
    { signal },
  );
  return data;
}

export async function fetchCatalogFilters(
  signal?: AbortSignal,
): Promise<CatalogFiltersResponse> {
  const { data } = await httpClient.get<CatalogFiltersResponse>(
    '/catalog/filters',
    { signal },
  );
  return data;
}

export async function fetchProducts(
  params: ProductListParams,
  signal?: AbortSignal,
): Promise<PageResponse<ProductCardResponse>> {
  const query: Record<string, string | number> = {};
  if (params.category) query['category'] = params.category;
  if (params.q?.trim()) query['q'] = params.q.trim();
  if (params.color) query['color'] = params.color;
  if (params.size) query['size'] = params.size;
  if (params.minPrice) query['minPrice'] = params.minPrice;
  if (params.maxPrice) query['maxPrice'] = params.maxPrice;
  if (params.sort) query['sort'] = params.sort;
  if (params.page !== undefined) query['page'] = params.page;
  if (params.pageSize !== undefined) query['pageSize'] = params.pageSize;

  const { data } = await httpClient.get<PageResponse<ProductCardResponse>>(
    '/products',
    { params: query, signal },
  );
  return data;
}

export async function fetchProduct(
  slug: string,
  signal?: AbortSignal,
): Promise<ProductDetailResponse> {
  const { data } = await httpClient.get<ProductDetailResponse>(
    `/products/${encodeURIComponent(slug)}`,
    { signal },
  );
  return data;
}

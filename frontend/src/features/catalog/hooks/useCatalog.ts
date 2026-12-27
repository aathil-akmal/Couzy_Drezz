import { useQuery } from '@tanstack/react-query';
import { queryKeys } from '../../../lib/queryKeys';
import {
  fetchCatalogFilters,
  fetchCategories,
  fetchCategory,
  fetchProduct,
  fetchProducts,
} from '../api/catalog';
import type { ProductListParams } from '../model/types';

export function useCategories() {
  return useQuery({
    queryKey: queryKeys.categories,
    queryFn: ({ signal }) => fetchCategories(signal),
    staleTime: 5 * 60_000,
  });
}

export function useCategory(slug: string | undefined) {
  return useQuery({
    queryKey: queryKeys.category(slug ?? ''),
    queryFn: ({ signal }) => fetchCategory(slug ?? '', signal),
    enabled: Boolean(slug),
    retry: false,
  });
}

export function useCatalogFilters() {
  return useQuery({
    queryKey: queryKeys.catalogFilters,
    queryFn: ({ signal }) => fetchCatalogFilters(signal),
    staleTime: 5 * 60_000,
  });
}

export function useProducts(params: ProductListParams, enabled = true) {
  return useQuery({
    queryKey: queryKeys.products(params),
    queryFn: ({ signal }) => fetchProducts(params, signal),
    enabled,
    retry: false,
  });
}

export function useProduct(slug: string | undefined) {
  return useQuery({
    queryKey: queryKeys.product(slug ?? ''),
    queryFn: ({ signal }) => fetchProduct(slug ?? '', signal),
    enabled: Boolean(slug),
    retry: false,
  });
}

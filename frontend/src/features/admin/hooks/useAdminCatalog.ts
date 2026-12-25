import { useQuery, type QueryClient } from '@tanstack/react-query';
import { queryKeys } from '../../../lib/queryKeys';
import {
  fetchAdminCategories,
  fetchAdminColors,
  fetchAdminProduct,
  fetchAdminProducts,
  fetchAdminSizes,
} from '../api/adminCatalog';
import type { AdminProductListParams } from '../model/types';

export function useAdminCategories() {
  return useQuery({
    queryKey: queryKeys.adminCategories,
    queryFn: ({ signal }) => fetchAdminCategories(signal),
    retry: false,
  });
}

export function useAdminColors() {
  return useQuery({
    queryKey: queryKeys.adminColors,
    queryFn: ({ signal }) => fetchAdminColors(signal),
    retry: false,
  });
}

export function useAdminSizes() {
  return useQuery({
    queryKey: queryKeys.adminSizes,
    queryFn: ({ signal }) => fetchAdminSizes(signal),
    retry: false,
  });
}

export function useAdminProducts(params: AdminProductListParams) {
  return useQuery({
    queryKey: queryKeys.adminProducts(params),
    queryFn: ({ signal }) => fetchAdminProducts(params, signal),
    retry: false,
  });
}

export function useAdminProduct(id: number | undefined) {
  return useQuery({
    queryKey: queryKeys.adminProduct(id ?? 0),
    queryFn: ({ signal }) => fetchAdminProduct(id ?? 0, signal),
    enabled: id !== undefined && Number.isFinite(id),
    retry: false,
  });
}

/** Refreshes admin lists and any public catalogue views after a mutation. */
export function invalidateCatalogQueries(queryClient: QueryClient) {
  void queryClient.invalidateQueries({ queryKey: ['admin'] });
  void queryClient.invalidateQueries({ queryKey: ['catalog'] });
}

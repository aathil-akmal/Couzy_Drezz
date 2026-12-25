import { httpClient } from '../../../lib/axios';
import type { PageResponse } from '../../catalog/model/types';
import type {
  AdminCategoryNode,
  AdminColorResponse,
  AdminImageResponse,
  AdminProductColorResponse,
  AdminProductDetailResponse,
  AdminProductListParams,
  AdminProductSummaryResponse,
  AdminSizeResponse,
  AdminVariantResponse,
  CategoryInput,
  ColorInput,
  ImageUpdateInput,
  ImageUploadInput,
  ProductCreateInput,
  ProductUpdateInput,
  SizeCreateInput,
  SizeUpdateInput,
  VariantCreateInput,
  VariantUpdateInput,
} from '../model/types';

/** Feature-owned admin catalogue API calls (Sections 7.10-7.11). */

export async function fetchAdminCategories(
  signal?: AbortSignal,
): Promise<AdminCategoryNode[]> {
  const { data } = await httpClient.get<AdminCategoryNode[]>(
    '/admin/categories',
    { signal },
  );
  return data;
}

export async function createAdminCategory(
  input: CategoryInput,
): Promise<AdminCategoryNode> {
  const { data } = await httpClient.post<AdminCategoryNode>(
    '/admin/categories',
    input,
  );
  return data;
}

export async function updateAdminCategory(
  id: number,
  input: CategoryInput,
): Promise<AdminCategoryNode> {
  const { data } = await httpClient.put<AdminCategoryNode>(
    `/admin/categories/${id}`,
    input,
  );
  return data;
}

export async function deleteAdminCategory(id: number): Promise<void> {
  await httpClient.delete(`/admin/categories/${id}`);
}

export async function fetchAdminColors(
  signal?: AbortSignal,
): Promise<AdminColorResponse[]> {
  const { data } = await httpClient.get<AdminColorResponse[]>('/admin/colors', {
    signal,
  });
  return data;
}

export async function createAdminColor(
  input: ColorInput,
): Promise<AdminColorResponse> {
  const { data } = await httpClient.post<AdminColorResponse>(
    '/admin/colors',
    input,
  );
  return data;
}

export async function updateAdminColor(
  id: number,
  input: ColorInput,
): Promise<AdminColorResponse> {
  const { data } = await httpClient.put<AdminColorResponse>(
    `/admin/colors/${id}`,
    input,
  );
  return data;
}

export async function deleteAdminColor(id: number): Promise<void> {
  await httpClient.delete(`/admin/colors/${id}`);
}

export async function fetchAdminSizes(
  signal?: AbortSignal,
): Promise<AdminSizeResponse[]> {
  const { data } = await httpClient.get<AdminSizeResponse[]>('/admin/sizes', {
    signal,
  });
  return data;
}

export async function createAdminSize(
  input: SizeCreateInput,
): Promise<AdminSizeResponse> {
  const { data } = await httpClient.post<AdminSizeResponse>(
    '/admin/sizes',
    input,
  );
  return data;
}

export async function updateAdminSize(
  id: number,
  input: SizeUpdateInput,
): Promise<AdminSizeResponse> {
  const { data } = await httpClient.put<AdminSizeResponse>(
    `/admin/sizes/${id}`,
    input,
  );
  return data;
}

export async function deleteAdminSize(id: number): Promise<void> {
  await httpClient.delete(`/admin/sizes/${id}`);
}

export async function fetchAdminProducts(
  params: AdminProductListParams,
  signal?: AbortSignal,
): Promise<PageResponse<AdminProductSummaryResponse>> {
  const query: Record<string, string | number> = {};
  if (params.q?.trim()) query['q'] = params.q.trim();
  if (params.status) query['status'] = params.status;
  if (params.categoryId) query['categoryId'] = params.categoryId;
  if (params.page !== undefined) query['page'] = params.page;
  if (params.pageSize !== undefined) query['pageSize'] = params.pageSize;
  const { data } = await httpClient.get<
    PageResponse<AdminProductSummaryResponse>
  >('/admin/products', { params: query, signal });
  return data;
}

export async function createAdminProduct(
  input: ProductCreateInput,
): Promise<AdminProductDetailResponse> {
  const { data } = await httpClient.post<AdminProductDetailResponse>(
    '/admin/products',
    input,
  );
  return data;
}

export async function fetchAdminProduct(
  id: number,
  signal?: AbortSignal,
): Promise<AdminProductDetailResponse> {
  const { data } = await httpClient.get<AdminProductDetailResponse>(
    `/admin/products/${id}`,
    { signal },
  );
  return data;
}

export async function updateAdminProduct(
  id: number,
  input: ProductUpdateInput,
): Promise<AdminProductDetailResponse> {
  const { data } = await httpClient.put<AdminProductDetailResponse>(
    `/admin/products/${id}`,
    input,
  );
  return data;
}

export async function deleteAdminProduct(id: number): Promise<void> {
  await httpClient.delete(`/admin/products/${id}`);
}

export async function attachAdminProductColor(
  productId: number,
  input: { colorId: number; displayOrder?: number },
): Promise<AdminProductColorResponse> {
  const { data } = await httpClient.post<AdminProductColorResponse>(
    `/admin/products/${productId}/colors`,
    input,
  );
  return data;
}

export async function updateAdminProductColor(
  productId: number,
  productColorId: number,
  input: { displayOrder: number; isActive: boolean },
): Promise<AdminProductColorResponse> {
  const { data } = await httpClient.put<AdminProductColorResponse>(
    `/admin/products/${productId}/colors/${productColorId}`,
    input,
  );
  return data;
}

export async function deleteAdminProductColor(
  productId: number,
  productColorId: number,
): Promise<void> {
  await httpClient.delete(
    `/admin/products/${productId}/colors/${productColorId}`,
  );
}

export async function createAdminVariant(
  productId: number,
  input: VariantCreateInput,
): Promise<AdminVariantResponse> {
  const { data } = await httpClient.post<AdminVariantResponse>(
    `/admin/products/${productId}/variants`,
    input,
  );
  return data;
}

export async function updateAdminVariant(
  productId: number,
  variantId: number,
  input: VariantUpdateInput,
): Promise<AdminVariantResponse> {
  const { data } = await httpClient.put<AdminVariantResponse>(
    `/admin/products/${productId}/variants/${variantId}`,
    input,
  );
  return data;
}

export async function deleteAdminVariant(
  productId: number,
  variantId: number,
): Promise<void> {
  await httpClient.delete(`/admin/products/${productId}/variants/${variantId}`);
}

export async function uploadAdminProductImage(
  productId: number,
  input: ImageUploadInput,
): Promise<AdminImageResponse> {
  const form = new FormData();
  form.append('file', input.file);
  form.append('altText', input.altText);
  if (input.productColorId !== null) {
    form.append('productColorId', String(input.productColorId));
  }
  if (input.displayOrder !== null) {
    form.append('displayOrder', String(input.displayOrder));
  }
  form.append('isPrimary', String(input.isPrimary));
  const { data } = await httpClient.post<AdminImageResponse>(
    `/admin/products/${productId}/images`,
    form,
  );
  return data;
}

export async function updateAdminProductImage(
  productId: number,
  imageId: number,
  input: ImageUpdateInput,
): Promise<AdminImageResponse> {
  const { data } = await httpClient.put<AdminImageResponse>(
    `/admin/products/${productId}/images/${imageId}`,
    input,
  );
  return data;
}

export async function deleteAdminProductImage(
  productId: number,
  imageId: number,
): Promise<void> {
  await httpClient.delete(`/admin/products/${productId}/images/${imageId}`);
}

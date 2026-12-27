/** Admin catalogue and inventory shapes (Sections 7.10-7.12). */

export type ProductStatus = 'DRAFT' | 'ACTIVE' | 'ARCHIVED';

export interface AdminCategoryNode {
  id: number;
  parentId: number | null;
  name: string;
  slug: string;
  description: string | null;
  imageKey: string | null;
  imageUrl: string | null;
  displayOrder: number;
  isActive: boolean;
  children: AdminCategoryNode[];
}

export interface CategoryInput {
  name: string;
  slug: string;
  description: string | null;
  parentId: number | null;
  displayOrder: number;
  isActive: boolean;
}

export interface AdminColorResponse {
  id: number;
  name: string;
  slug: string;
  hexCode: string;
  isActive: boolean;
}

export interface ColorInput {
  name: string;
  slug: string;
  hexCode: string;
  isActive: boolean;
}

export interface AdminSizeResponse {
  id: number;
  code: string;
  label: string;
  displayOrder: number;
  isActive: boolean;
}

export interface SizeCreateInput {
  code: string;
  label: string;
  displayOrder: number;
  isActive: boolean;
}

export interface SizeUpdateInput {
  label: string;
  displayOrder: number;
  isActive: boolean;
}

export interface AdminInventorySnapshot {
  quantityOnHand: number;
  quantityReserved: number;
  availableQuantity: number;
  lowStockThreshold: number;
  lowStock: boolean;
  version: number;
}

export interface AdminProductColorResponse {
  productColorId: number;
  colorId: number;
  name: string;
  slug: string;
  hexCode: string;
  displayOrder: number;
  isActive: boolean;
}

export interface AdminVariantResponse {
  variantId: number;
  productColorId: number;
  sizeId: number;
  sizeCode: string;
  sizeLabel: string;
  sku: string;
  priceOverride: string | null;
  effectivePrice: string;
  isActive: boolean;
  version: number;
  inventory: AdminInventorySnapshot;
}

export interface AdminImageResponse {
  id: number;
  url: string;
  altText: string;
  productColorId: number | null;
  displayOrder: number;
  isPrimary: boolean;
}

export interface AdminProductSummaryResponse {
  id: number;
  name: string;
  slug: string;
  categoryId: number;
  categoryName: string | null;
  status: ProductStatus;
  basePrice: string;
  priceFrom: string;
  currency: string;
  isFeatured: boolean;
  variantCount: number;
  primaryImage: string | null;
  primaryImageAlt: string | null;
  version: number;
  updatedAt: string;
}

export interface AdminProductDetailResponse {
  id: number;
  name: string;
  slug: string;
  categoryId: number;
  categoryName: string;
  categorySlug: string;
  shortDescription: string | null;
  description: string;
  basePrice: string;
  currency: string;
  status: ProductStatus;
  isFeatured: boolean;
  ratingAverage: number;
  reviewCount: number;
  version: number;
  createdAt: string;
  updatedAt: string;
  images: AdminImageResponse[];
  colors: AdminProductColorResponse[];
  variants: AdminVariantResponse[];
}

export interface ProductCreateInput {
  name: string;
  slug: string;
  categoryId: number;
  shortDescription: string | null;
  description: string;
  basePrice: number;
  currency: string;
  isFeatured: boolean;
}

export interface ProductUpdateInput {
  name: string;
  slug: string;
  categoryId: number;
  shortDescription: string | null;
  description: string;
  basePrice: number;
  currency: string;
  isFeatured: boolean;
  status: ProductStatus;
  version: number;
}

export interface VariantCreateInput {
  productColorId: number;
  sizeId: number;
  sku: string;
  priceOverride: number | null;
  initialStock: number | null;
}

export interface VariantUpdateInput {
  priceOverride: number | null;
  isActive: boolean;
  version: number;
}

export interface ImageUpdateInput {
  altText: string;
  productColorId: number | null;
  displayOrder: number;
  isPrimary: boolean;
}

export interface ImageUploadInput {
  file: File;
  altText: string;
  productColorId: number | null;
  displayOrder: number | null;
  isPrimary: boolean;
}

export interface InventoryViewResponse {
  variantId: number;
  productId: number | null;
  productName: string | null;
  productSlug: string | null;
  sku: string;
  colorName: string | null;
  sizeLabel: string | null;
  quantityOnHand: number;
  quantityReserved: number;
  availableQuantity: number;
  lowStockThreshold: number;
  lowStock: boolean;
  version: number;
  updatedAt: string;
}

export interface InventoryMovementResponse {
  id: number;
  variantId: number;
  orderId: number | null;
  type: string;
  onHandDelta: number;
  reservedDelta: number;
  reason: string | null;
  actorUserId: number | null;
  createdAt: string;
}

export interface InventoryAdjustmentInput {
  variantId: number;
  type: 'STOCK_IN' | 'ADJUSTMENT';
  onHandDelta: number;
  reason?: string;
}

export interface AdminProductListParams {
  q?: string;
  status?: string;
  categoryId?: string;
  page?: number;
  pageSize?: number;
}

export interface AdminInventoryListParams {
  q?: string;
  lowStock?: boolean;
  page?: number;
  pageSize?: number;
}

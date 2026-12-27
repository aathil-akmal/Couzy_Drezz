/** Public catalogue shapes (Architecture Plan Section 7.4). */

export interface CategoryTreeNode {
  id: number;
  name: string;
  slug: string;
  description: string | null;
  imageUrl: string | null;
  displayOrder: number;
  isActive: boolean;
  children: CategoryTreeNode[];
}

export interface CategoryBreadcrumb {
  id: number;
  name: string;
  slug: string;
}

export interface CategoryDetailResponse {
  id: number;
  name: string;
  slug: string;
  description: string | null;
  imageUrl: string | null;
  displayOrder: number;
  isActive: boolean;
  breadcrumb: CategoryBreadcrumb[];
  children: CategoryTreeNode[];
}

export interface ColorFilterOption {
  id: number;
  name: string;
  slug: string;
  hexCode: string;
}

export interface SizeFilterOption {
  id: number;
  code: string;
  label: string;
}

export interface CatalogFiltersResponse {
  colors: ColorFilterOption[];
  sizes: SizeFilterOption[];
}

export interface PageResponse<T> {
  items: T[];
  page: number;
  pageSize: number;
  totalItems: number;
  totalPages: number;
}

export interface ProductColorSwatch {
  colorId: number;
  name: string;
  slug: string;
  hexCode: string;
}

export interface ProductCardResponse {
  id: number;
  name: string;
  slug: string;
  basePrice: string;
  currency: string;
  priceFrom: string;
  primaryImage: string | null;
  primaryImageAlt: string | null;
  hoverImage: string | null;
  hoverImageAlt: string | null;
  colors: ProductColorSwatch[];
  ratingAverage: number;
  reviewCount: number;
  inStock: boolean;
  isFeatured: boolean;
}

export interface ProductImageResponse {
  id: number;
  url: string;
  altText: string;
  productColorId: number | null;
  displayOrder: number;
  isPrimary: boolean;
}

export interface ProductSizeOption {
  sizeId: number;
  code: string;
  label: string;
  variantId: number;
  sku: string;
  price: string;
  availableQuantity: number;
  inStock: boolean;
  lowStockThreshold: number;
  lowStock: boolean;
}

export interface ProductColorOption {
  productColorId: number;
  colorId: number;
  name: string;
  slug: string;
  hexCode: string;
  galleryImageIds: number[];
  sizes: ProductSizeOption[];
}

export interface ProductDetailResponse {
  id: number;
  name: string;
  slug: string;
  shortDescription: string | null;
  description: string;
  basePrice: string;
  currency: string;
  category: { id: number; name: string; slug: string };
  ratingAverage: number;
  reviewCount: number;
  isFeatured: boolean;
  images: ProductImageResponse[];
  colors: ProductColorOption[];
}

export type ProductSort =
  'newest' | 'price_asc' | 'price_desc' | 'rating' | 'featured';

export const PRODUCT_SORT_OPTIONS: { value: ProductSort; label: string }[] = [
  { value: 'newest', label: 'Newest' },
  { value: 'featured', label: 'Featured' },
  { value: 'price_asc', label: 'Price: low to high' },
  { value: 'price_desc', label: 'Price: high to low' },
  { value: 'rating', label: 'Top rated' },
];

export const PRODUCT_SORTS: readonly ProductSort[] = PRODUCT_SORT_OPTIONS.map(
  (option) => option.value,
);

export interface ProductListParams {
  category?: string;
  q?: string;
  color?: string;
  size?: string;
  minPrice?: string;
  maxPrice?: string;
  sort?: ProductSort;
  page?: number;
  pageSize?: number;
}

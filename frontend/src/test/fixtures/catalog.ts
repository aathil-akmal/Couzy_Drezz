import type {
  AdminCategoryNode,
  AdminColorResponse,
  AdminProductColorResponse,
  AdminProductDetailResponse,
  AdminProductSummaryResponse,
  AdminSizeResponse,
  AdminVariantResponse,
  InventoryMovementResponse,
  InventoryViewResponse,
} from '../../features/admin/model/types';
import type {
  CatalogFiltersResponse,
  CategoryTreeNode,
  PageResponse,
  ProductCardResponse,
  ProductDetailResponse,
} from '../../features/catalog/model/types';

export const TEST_CATEGORIES: CategoryTreeNode[] = [
  {
    id: 1,
    name: 'Women',
    slug: 'women',
    description: 'Soft silhouettes for every day.',
    imageUrl: null,
    displayOrder: 1,
    isActive: true,
    children: [
      {
        id: 11,
        name: 'Dresses',
        slug: 'dresses',
        description: 'Easy dresses for warm days.',
        imageUrl: null,
        displayOrder: 1,
        isActive: true,
        children: [],
      },
    ],
  },
  {
    id: 2,
    name: 'Men',
    slug: 'men',
    description: 'Relaxed everyday staples.',
    imageUrl: null,
    displayOrder: 2,
    isActive: true,
    children: [],
  },
  {
    id: 3,
    name: 'Kids',
    slug: 'kids',
    description: 'Playful pieces for little ones.',
    imageUrl: null,
    displayOrder: 3,
    isActive: true,
    children: [],
  },
];

export const TEST_FILTERS: CatalogFiltersResponse = {
  colors: [
    { id: 1, name: 'Blush', slug: 'blush', hexCode: '#F2C9CE' },
    { id: 2, name: 'Sage', slug: 'sage', hexCode: '#B7C9B1' },
  ],
  sizes: [
    { id: 1, code: 'S', label: 'S' },
    { id: 2, code: 'M', label: 'M' },
    { id: 3, code: 'L', label: 'L' },
  ],
};

export const TEST_PRODUCT_CARDS: ProductCardResponse[] = [
  {
    id: 101,
    name: 'Linen Wrap Dress',
    slug: 'linen-wrap-dress',
    basePrice: '6500.00',
    currency: 'LKR',
    priceFrom: '6500.00',
    primaryImage: '/api/v1/media/products/101/primary.jpg',
    primaryImageAlt: 'Linen Wrap Dress front',
    hoverImage: '/api/v1/media/products/101/hover.jpg',
    hoverImageAlt: 'Linen Wrap Dress back',
    colors: [{ colorId: 1, name: 'Blush', slug: 'blush', hexCode: '#F2C9CE' }],
    ratingAverage: 4.5,
    reviewCount: 2,
    inStock: true,
    isFeatured: true,
  },
  {
    id: 102,
    name: 'Cotton Tee',
    slug: 'cotton-tee',
    basePrice: '2200.00',
    currency: 'LKR',
    priceFrom: '2200.00',
    primaryImage: null,
    primaryImageAlt: null,
    hoverImage: null,
    hoverImageAlt: null,
    colors: [],
    ratingAverage: 0,
    reviewCount: 0,
    inStock: false,
    isFeatured: false,
  },
];

export const TEST_PRODUCT_DETAIL: ProductDetailResponse = {
  id: 101,
  name: 'Linen Wrap Dress',
  slug: 'linen-wrap-dress',
  shortDescription: 'A breezy wrap dress in washed linen.',
  description: 'Cut from breathable linen with a flattering wrap waist.',
  basePrice: '6500.00',
  currency: 'LKR',
  category: { id: 11, name: 'Dresses', slug: 'dresses' },
  ratingAverage: 4.5,
  reviewCount: 2,
  isFeatured: true,
  images: [
    {
      id: 1001,
      url: '/api/v1/media/products/101/blush-front.jpg',
      altText: 'Blush front',
      productColorId: 501,
      displayOrder: 0,
      isPrimary: true,
    },
    {
      id: 1002,
      url: '/api/v1/media/products/101/blush-back.jpg',
      altText: 'Blush back',
      productColorId: 501,
      displayOrder: 1,
      isPrimary: false,
    },
    {
      id: 1003,
      url: '/api/v1/media/products/101/sage-front.jpg',
      altText: 'Sage front',
      productColorId: 502,
      displayOrder: 2,
      isPrimary: false,
    },
  ],
  colors: [
    {
      productColorId: 501,
      colorId: 1,
      name: 'Blush',
      slug: 'blush',
      hexCode: '#F2C9CE',
      galleryImageIds: [1001, 1002],
      sizes: [
        {
          sizeId: 1,
          code: 'S',
          label: 'S',
          variantId: 2001,
          sku: 'LWD-BLUSH-S',
          price: '6500.00',
          availableQuantity: 2,
          inStock: true,
          lowStockThreshold: 3,
          lowStock: true,
        },
        {
          sizeId: 2,
          code: 'M',
          label: 'M',
          variantId: 2002,
          sku: 'LWD-BLUSH-M',
          price: '6800.00',
          availableQuantity: 0,
          inStock: false,
          lowStockThreshold: 3,
          lowStock: true,
        },
      ],
    },
    {
      productColorId: 502,
      colorId: 2,
      name: 'Sage',
      slug: 'sage',
      hexCode: '#B7C9B1',
      galleryImageIds: [1003],
      sizes: [
        {
          sizeId: 3,
          code: 'L',
          label: 'L',
          variantId: 2003,
          sku: 'LWD-SAGE-L',
          price: '6500.00',
          availableQuantity: 12,
          inStock: true,
          lowStockThreshold: 3,
          lowStock: false,
        },
      ],
    },
  ],
};

export function pageOf<T>(
  items: T[],
  overrides: Partial<PageResponse<T>> = {},
): PageResponse<T> {
  const page = overrides.page ?? 1;
  const pageSize = overrides.pageSize ?? 12;
  const totalItems = overrides.totalItems ?? items.length;
  return {
    items,
    page,
    pageSize,
    totalItems,
    totalPages:
      overrides.totalPages ?? Math.max(1, Math.ceil(totalItems / pageSize)),
  };
}

export const ADMIN_CATEGORIES: AdminCategoryNode[] = [
  {
    id: 1,
    parentId: null,
    name: 'Women',
    slug: 'women',
    description: null,
    imageKey: null,
    imageUrl: null,
    displayOrder: 1,
    isActive: true,
    children: [
      {
        id: 11,
        parentId: 1,
        name: 'Dresses',
        slug: 'dresses',
        description: null,
        imageKey: null,
        imageUrl: null,
        displayOrder: 1,
        isActive: true,
        children: [],
      },
    ],
  },
  {
    id: 2,
    parentId: null,
    name: 'Men',
    slug: 'men',
    description: null,
    imageKey: null,
    imageUrl: null,
    displayOrder: 2,
    isActive: true,
    children: [],
  },
];

export const ADMIN_COLORS: AdminColorResponse[] = [
  { id: 1, name: 'Blush', slug: 'blush', hexCode: '#F2C9CE', isActive: true },
  { id: 2, name: 'Sage', slug: 'sage', hexCode: '#B7C9B1', isActive: true },
  { id: 3, name: 'Ink', slug: 'ink', hexCode: '#222222', isActive: true },
];

export const ADMIN_SIZES: AdminSizeResponse[] = [
  { id: 1, code: 'S', label: 'S', displayOrder: 1, isActive: true },
  { id: 2, code: 'M', label: 'M', displayOrder: 2, isActive: true },
  { id: 3, code: 'L', label: 'L', displayOrder: 3, isActive: true },
];

export const ADMIN_PRODUCT_COLORS: AdminProductColorResponse[] = [
  {
    productColorId: 501,
    colorId: 1,
    name: 'Blush',
    slug: 'blush',
    hexCode: '#F2C9CE',
    displayOrder: 0,
    isActive: true,
  },
];

export const ADMIN_VARIANTS: AdminVariantResponse[] = [
  {
    variantId: 2001,
    productColorId: 501,
    sizeId: 1,
    sizeCode: 'S',
    sizeLabel: 'S',
    sku: 'LWD-BLUSH-S',
    priceOverride: null,
    effectivePrice: '6500.00',
    isActive: true,
    version: 0,
    inventory: {
      quantityOnHand: 5,
      quantityReserved: 0,
      availableQuantity: 5,
      lowStockThreshold: 3,
      lowStock: false,
      version: 0,
    },
  },
];

export const ADMIN_PRODUCT_DETAIL: AdminProductDetailResponse = {
  id: 101,
  name: 'Linen Wrap Dress',
  slug: 'linen-wrap-dress',
  categoryId: 11,
  categoryName: 'Dresses',
  categorySlug: 'dresses',
  shortDescription: 'A breezy wrap dress in washed linen.',
  description: 'Cut from breathable linen with a flattering wrap waist.',
  basePrice: '6500.00',
  currency: 'LKR',
  status: 'DRAFT',
  isFeatured: false,
  ratingAverage: 0,
  reviewCount: 0,
  version: 2,
  createdAt: '2026-12-20T08:00:00Z',
  updatedAt: '2026-12-21T08:00:00Z',
  images: [
    {
      id: 1001,
      url: '/api/v1/media/products/101/primary.jpg',
      altText: 'Linen Wrap Dress front',
      productColorId: 501,
      displayOrder: 0,
      isPrimary: true,
    },
  ],
  colors: ADMIN_PRODUCT_COLORS,
  variants: ADMIN_VARIANTS,
};

export const ADMIN_PRODUCT_DRAFT_NO_IMAGES: AdminProductDetailResponse = {
  ...ADMIN_PRODUCT_DETAIL,
  id: 102,
  name: 'Cotton Tee',
  slug: 'cotton-tee',
  images: [],
};

export const ADMIN_PRODUCT_SUMMARIES: AdminProductSummaryResponse[] = [
  {
    id: 101,
    name: 'Linen Wrap Dress',
    slug: 'linen-wrap-dress',
    categoryId: 11,
    categoryName: 'Dresses',
    status: 'DRAFT',
    basePrice: '6500.00',
    priceFrom: '6500.00',
    currency: 'LKR',
    isFeatured: false,
    variantCount: 1,
    primaryImage: '/api/v1/media/products/101/primary.jpg',
    primaryImageAlt: 'Linen Wrap Dress front',
    version: 2,
    updatedAt: '2026-12-21T08:00:00Z',
  },
];

export const TEST_INVENTORY: InventoryViewResponse[] = [
  {
    variantId: 2001,
    productId: 101,
    productName: 'Linen Wrap Dress',
    productSlug: 'linen-wrap-dress',
    sku: 'LWD-BLUSH-S',
    colorName: 'Blush',
    sizeLabel: 'S',
    quantityOnHand: 2,
    quantityReserved: 1,
    availableQuantity: 1,
    lowStockThreshold: 3,
    lowStock: true,
    version: 0,
    updatedAt: '2026-12-21T08:00:00Z',
  },
];

export const TEST_MOVEMENTS: InventoryMovementResponse[] = [
  {
    id: 1,
    variantId: 2001,
    orderId: null,
    type: 'STOCK_IN',
    onHandDelta: 5,
    reservedDelta: 0,
    reason: 'Initial delivery',
    actorUserId: 7,
    createdAt: '2026-12-21T08:00:00Z',
  },
];

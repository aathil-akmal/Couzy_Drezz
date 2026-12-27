export const queryKeys = {
  health: ['health'] as const,
  accountProfile: ['account', 'profile'] as const,
  categories: ['catalog', 'categories'] as const,
  category: (slug: string) => ['catalog', 'categories', slug] as const,
  catalogFilters: ['catalog', 'filters'] as const,
  products: (params: object) => ['catalog', 'products', params] as const,
  product: (slug: string) => ['catalog', 'product', slug] as const,
  adminCategories: ['admin', 'categories'] as const,
  adminColors: ['admin', 'colors'] as const,
  adminSizes: ['admin', 'sizes'] as const,
  adminProducts: (params: object) => ['admin', 'products', params] as const,
  adminProduct: (id: number) => ['admin', 'product', id] as const,
  adminInventory: (params: object) => ['admin', 'inventory', params] as const,
  adminMovements: (variantId: number, page: number) =>
    ['admin', 'inventory', variantId, 'movements', page] as const,
};

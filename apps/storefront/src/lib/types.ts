export type CategoryItem = {
  id: string;
  name: string;
  slug: string;
  parentId: string | null;
  sortOrder: number;
};
export type BrandItem = { name: string; slug: string; productCount: number };

export type ProductCardData = {
  id: string;
  name: string;
  slug: string;
  brand: string | null;
  brandSlug: string | null;
  priceMinor: number;
  compareAtPriceMinor: number | null;
  currency: string;
  inStock: boolean;
  imageUrl: string | null;
  imageAlt: string | null;
};

export type VariantItem = {
  id: string;
  sku: string;
  name: string;
  attributes: Record<string, string>;
  priceMinor: number;
  compareAtPriceMinor: number | null;
  currency: string;
  inStock: boolean;
  lowStock: boolean;
};

export type ProductDetailData = {
  id: string;
  name: string;
  slug: string;
  description: string | null;
  brand: string | null;
  brandSlug: string | null;
  categories: { name: string; slug: string }[];
  variants: VariantItem[];
  images: {
    id: string;
    url: string;
    alt: string | null;
    variantId: string | null;
  }[];
  updatedAt: string | null;
};

export type PageResult<T> = {
  items: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
};

// Sepet yanıtının yalnızca bu ekranın kullandığı kısmı.
export type Cart = {
  items: unknown[];
  itemCount: number;
  subtotalMinor: number;
  currency: string;
  hasIssues: boolean;
};

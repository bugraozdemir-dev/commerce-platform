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

export type CartLine = {
  variantId: string;
  productId: string;
  productName: string;
  productSlug: string;
  sku: string;
  variantName: string;
  attributes: Record<string, string>;
  quantity: number;
  unitPriceMinor: number;
  lineTotalMinor: number;
  availableQuantity: number;
  issue: "UNAVAILABLE" | "OUT_OF_STOCK" | "INSUFFICIENT_STOCK" | null;
};

export type Cart = {
  items: CartLine[];
  itemCount: number;
  subtotalMinor: number;
  currency: string;
  hasIssues: boolean;
};

export type PostalAddress = {
  recipientName: string;
  phone: string;
  province: string;
  district: string;
  neighborhood: string | null;
  addressLine: string;
  postalCode: string | null;
};

export type QuoteLine = {
  variantId: string;
  productName: string;
  productSlug: string;
  variantName: string;
  quantity: number;
  listUnitPriceMinor: number;
  unitPriceMinor: number;
  discountMinor: number;
  lineTotalMinor: number;
  issue: string | null;
};

export type ShippingOption = {
  code: string;
  name: string;
  carrierCode: string;
  feeMinor: number;
  baseFeeMinor: number;
  free: boolean;
  amountToFreeMinor: number | null;
  currency: string;
  estimatedDaysMin: number;
  estimatedDaysMax: number;
};

export type CouponResult = {
  code: string;
  status: "APPLIED" | "SUPERSEDED" | "INVALID";
  reason: string | null;
  message: string | null;
};

export type QuoteView = {
  quote: {
    lines: QuoteLine[];
    shipping: { code: string; name: string; feeMinor: number; free: boolean };
    totals: {
      itemsSubtotalMinor: number;
      discountMinor: number;
      shippingMinor: number;
      totalMinor: number;
      taxIncludedMinor: number;
      currency: string;
    };
    discounts: {
      promotionId: string;
      name: string;
      couponCode: string | null;
      discountMinor: number;
    }[];
  };
  shippingOptions: ShippingOption[];
  selectedShippingCode: string;
  hasIssues: boolean;
  coupon: CouponResult | null;
};

export type OrderItem = {
  productName: string;
  variantName: string;
  quantity: number;
  unitPriceMinor: number;
  discountMinor: number;
  lineTotalMinor: number;
};

export type OrderViewData = {
  id: string;
  orderNumber: string;
  status: string;
  createdAt: string;
  contactEmail: string;
  shippingAddress: PostalAddress;
  items: OrderItem[];
  shipping: {
    name: string;
    carrierCode: string;
    feeMinor: number;
    estimatedDaysMin: number;
    estimatedDaysMax: number;
  };
  totals: {
    itemsSubtotalMinor: number;
    discountMinor: number;
    shippingMinor: number;
    totalMinor: number;
    taxIncludedMinor: number;
    currency: string;
  };
  discounts: {
    name: string;
    couponCode: string | null;
    discountMinor: number;
  }[];
  paymentDeadline: string | null;
  cancellable: boolean;
};

export type PaymentViewData = {
  id: string;
  status: string;
  amountMinor: number;
  currency: string;
  redirectUrl: string | null;
  failureCode: string | null;
  retryable: boolean;
};

export type Customer = {
  id: string;
  email: string;
  firstName: string;
  lastName: string;
  emailVerified: boolean;
};

export type SavedAddress = {
  id: string;
  label: string;
  recipientName: string;
  phone: string;
  province: string;
  district: string;
  neighborhood: string | null;
  addressLine: string;
  postalCode: string | null;
  defaultAddress: boolean;
};

export type OrderSummaryData = {
  orderNumber: string;
  status: string;
  createdAt: string;
  totalMinor: number;
  currency: string;
  itemCount: number;
};

export type ShipmentData = {
  status: "CREATED" | "IN_TRANSIT" | "DELIVERED";
  carrierCode: string;
  trackingNumber: string | null;
  shippedAt: string | null;
  deliveredAt: string | null;
  items: { productName: string; variantName: string; quantity: number }[];
};

export type GroupData = {
  code: string;
  name: string;
  description: string | null;
  validityDays: number;
};

export type MembershipData = {
  id: string;
  groupCode: string;
  groupName: string;
  status:
    | "PENDING"
    | "APPROVED"
    | "REJECTED"
    | "REVOKED"
    | "EXPIRED"
    | "WITHDRAWN";
  appliedAt: string;
  validUntil: string | null;
  decidedAt: string | null;
  rejectionReason: string | null;
};

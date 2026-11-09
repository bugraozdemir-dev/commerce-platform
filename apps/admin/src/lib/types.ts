export type PageResponse<T> = {
  items: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
};

// Backend yanıt tipleri (OpenAPI'den otomatik üretmeye ileride geçeceğiz).
export type Warehouse = {
  id: string;
  code: string;
  name: string;
  city: string | null;
  addressLine: string | null;
  active: boolean;
};

export type VariantStatus = "ACTIVE" | "INACTIVE";

export type Variant = {
  id: string;
  productId: string;
  sku: string;
  name: string;
  attributes: Record<string, string>;
  priceMinor: number;
  compareAtPriceMinor: number | null;
  currency: string;
  taxRatePercent: number;
  barcode: string | null;
  weightGrams: number | null;
  status: VariantStatus;
};

export type ProductStatus = "DRAFT" | "ACTIVE" | "ARCHIVED";

export type ProductSummary = {
  id: string;
  name: string;
  slug: string;
  brand: string | null;
  status: ProductStatus;
  createdAt: string;
};

export type ProductDetail = {
  id: string;
  name: string;
  slug: string;
  description: string | null;
  brandId: string | null;
  brandName: string | null;
  status: ProductStatus;
  categoryIds: string[];
  variants: Variant[];
  createdAt: string;
};

export type StockLevel = {
  warehouseId: string;
  warehouseCode: string;
  warehouseName: string;
  onHand: number;
  reserved: number;
  available: number;
};

export type StockAdjustmentResult = {
  inventoryItemId: string;
  onHand: number;
  reserved: number;
  available: number;
};

export type Brand = {
  id: string;
  name: string;
  slug: string;
  active: boolean;
  productCount: number;
};

export type Category = {
  id: string;
  name: string;
  slug: string;
  parentId: string | null;
  sortOrder: number;
  active: boolean;
};

export type MembershipStatus =
  | "PENDING"
  | "APPROVED"
  | "REJECTED"
  | "REVOKED"
  | "EXPIRED"
  | "WITHDRAWN";

export type ReviewItem = {
  id: string;
  status: MembershipStatus;
  appliedAt: string;
  decidedAt: string | null;
  validUntil: string | null;
  groupCode: string;
  groupName: string;
  customerId: string;
  customerEmail: string;
  customerName: string;
  hasDocument: boolean;
};

export type CustomerGroup = {
  id: string;
  code: string;
  name: string;
  description: string | null;
  validityDays: number;
  active: boolean;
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

export type AdminOrderSummary = {
  orderNumber: string;
  status: string;
  createdAt: string;
  contactEmail: string;
  totalMinor: number;
  currency: string;
  itemCount: number;
  registered: boolean;
};

export type AdminOrderItem = {
  id: string;
  variantId: string;
  sku: string;
  productName: string;
  variantName: string;
  attributes: Record<string, string>;
  quantity: number;
  listUnitPriceMinor: number;
  unitPriceMinor: number;
  discountMinor: number;
  lineTotalMinor: number;
  taxRatePercent: number;
  lineTaxMinor: number;
};

export type AdminOrderDetail = {
  id: string;
  orderNumber: string;
  status: string;
  createdAt: string;
  contactEmail: string;
  customerId: string | null;
  shippingAddress: PostalAddress;
  billingAddress: PostalAddress;
  items: AdminOrderItem[];
  shipping: {
    code: string;
    name: string;
    carrierCode: string;
    feeMinor: number;
    taxRatePercent: number;
    taxMinor: number;
    estimatedDaysMin: number;
    estimatedDaysMax: number;
  };
  totals: {
    itemsSubtotalMinor: number;
    discountMinor: number;
    shippingMinor: number;
    totalMinor: number;
    taxIncludedMinor: number;
    taxBreakdown: { ratePercent: number; taxMinor: number }[];
    currency: string;
  };
  discounts: {
    promotionId: string;
    name: string;
    couponCode: string | null;
    discountMinor: number;
  }[];
  history: {
    fromStatus: string | null;
    toStatus: string;
    reason: string | null;
    actorType: string;
    actorId: string | null;
    createdAt: string;
  }[];
  consent: {
    distanceSalesVersion: string | null;
    acceptedAt: string | null;
    ip: string | null;
  };
  cancelReason: string | null;
  paymentDeadline: string | null;
  paymentStarted: boolean;
};

export type AdminPayment = {
  id: string;
  provider: string;
  status: string;
  amountMinor: number;
  refundedMinor: number;
  refundPendingMinor: number;
  currency: string;
  providerReference: string | null;
  failureCode: string | null;
  needsReview: boolean;
  reviewReason: string | null;
  createdAt: string;
};

export type RefundItem = {
  orderItemId: string;
  quantity: number;
  amountMinor: number;
  restockedQuantity: number;
};

export type Refund = {
  id: string;
  paymentId: string;
  orderId: string;
  kind: string;
  status: string;
  amountMinor: number;
  shippingMinor: number;
  currency: string;
  reason: string;
  note: string | null;
  failureCode: string | null;
  createdAt: string;
  items: RefundItem[];
};

export type ReviewPayment = {
  paymentId: string;
  orderNumber: string;
  provider: string;
  status: string;
  amountMinor: number;
  refundedMinor: number;
  reviewReason: string;
  createdAt: string;
};

export type ShippingMethod = {
  id: string;
  code: string;
  name: string;
  carrierCode: string;
  baseFeeMinor: number;
  freeThresholdMinor: number | null;
  taxRatePercent: number;
  currency: string;
  estimatedDaysMin: number;
  estimatedDaysMax: number;
  sortOrder: number;
  active: boolean;
  defaultMethod: boolean;
};

export type TargetType = "BRAND" | "CATEGORY" | "PRODUCT" | "VARIANT";

export type PromotionTarget = {
  type: TargetType;
  id: string;
  name: string | null;
};

export type Promotion = {
  id: string;
  name: string;
  description: string | null;
  couponCode: string | null;
  active: boolean;
  state: "ACTIVE" | "SCHEDULED" | "ENDED" | "INACTIVE";
  startsAt: string | null;
  endsAt: string | null;
  priority: number;
  stackable: boolean;
  effectType: "PERCENT" | "AMOUNT";
  percent: number | null;
  amountMinor: number | null;
  maxDiscountMinor: number | null;
  minSubtotalMinor: number | null;
  usageLimitTotal: number | null;
  usageLimitPerCustomer: number | null;
  groupCodes: string[];
  targets: PromotionTarget[];
  usageCount: number;
  createdAt: string;
};

export type SandboxPayment = {
  id: string;
  orderNumber: string;
  status: string;
  amountMinor: number;
  refundedMinor: number;
  refundPendingMinor: number;
  needsReview: boolean;
  createdAt: string;
};

export type SandboxRefund = {
  id: string;
  paymentId: string;
  orderNumber: string;
  status: string;
  amountMinor: number;
  createdAt: string;
};

export type SandboxOverview = {
  paymentBehavior: string;
  refundBehavior: string;
  paymentCount: number;
  refundCount: number;
  payments: SandboxPayment[];
  refunds: SandboxRefund[];
};

export type AdminAccount = {
  id: string;
  email: string;
  role: "OWNER" | "ORDER_MANAGER" | "CATALOG_MANAGER" | "SUPPORT";
  active: boolean;
  invited: boolean;
  locked: boolean;
  lastLoginAt: string | null;
  createdAt: string;
};

export type Shipment = {
  id: string;
  status: "REQUESTED" | "CREATED" | "IN_TRANSIT" | "DELIVERED" | "CANCELLED";
  carrierCode: string;
  trackingNumber: string | null;
  labelUrl: string | null;
  failureCode: string | null;
  createdAt: string;
  shippedAt: string | null;
  deliveredAt: string | null;
  items: { orderItemId: string; quantity: number }[];
};

export type ShippableItem = {
  orderItemId: string;
  sku: string;
  productName: string;
  variantName: string;
  ordered: number;
  refunded: number;
  inShipments: number;
  shippable: number;
};

export type Shippable = {
  canCreate: boolean;
  blockedReason: string | null;
  items: ShippableItem[];
};

export type SandboxShippingOverview = {
  behavior: string;
  shipmentCount: number;
  shipments: {
    id: string;
    orderNumber: string;
    status: string;
    trackingNumber: string | null;
    createdAt: string;
  }[];
};

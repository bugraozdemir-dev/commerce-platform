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

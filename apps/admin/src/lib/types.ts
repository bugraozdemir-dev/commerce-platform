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

export type ProductStatus = "DRAFT" | "ACTIVE" | "ARCHIVED";

export type ProductSummary = {
   id: string;
   name: string;
   slug: string;
   brandName: string | null;
   status: ProductStatus;
   createdAt: string;
};

export type Brand = {
   id: string;
   name: string;
   slug: string;
   active: boolean;
   productCount: number;
};

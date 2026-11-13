import { cacheLife } from "next/cache";
import type {
  BrandItem,
  CategoryItem,
  PageResult,
  ProductCardData,
  ProductDetailData,
} from "@/lib/types";

const backend = process.env.BACKEND_URL ?? "http://localhost:8080";

// 404 -> null; başka hata -> istisna (önbelleğe alınmaz, hata sayfası gösterilir).
async function get<T>(path: string): Promise<T | null> {
  const res = await fetch(`${backend}/api/v1/catalog${path}`);
  if (res.status === 404) return null;
  if (!res.ok)
    throw new Error(`Katalog isteği başarısız (${res.status}): ${path}`);
  return (await res.json()) as T;
}

export async function getCategories(): Promise<CategoryItem[]> {
  "use cache";
  cacheLife("minutes");
  return (await get<CategoryItem[]>("/categories")) ?? [];
}

export async function getBrands(): Promise<BrandItem[]> {
  "use cache";
  cacheLife("minutes");
  return (await get<BrandItem[]>("/brands")) ?? [];
}

/** query: hazır sorgu metni (önbellek anahtarı). Bilinmeyen kategori -> null. */
export async function getProducts(
  query: string,
): Promise<PageResult<ProductCardData> | null> {
  "use cache";
  cacheLife("minutes");
  return get<PageResult<ProductCardData>>(`/products?${query}`);
}

export async function getProduct(
  slug: string,
): Promise<ProductDetailData | null> {
  "use cache";
  cacheLife("minutes");
  return get<ProductDetailData>(`/products/${encodeURIComponent(slug)}`);
}

/** Sitemap için tüm yayındaki ürün adresleri (48'lik sayfalar; üst sınır 200 sayfa). */
export async function getAllProductSlugs(): Promise<string[]> {
  "use cache";
  cacheLife("hours");
  const slugs: string[] = [];
  for (let page = 0; page < 200; page++) {
    const result = await get<PageResult<ProductCardData>>(
      `/products?size=48&sort=newest&page=${page}`,
    );
    if (!result) break;
    slugs.push(...result.items.map((p) => p.slug));
    if (page + 1 >= result.totalPages) break;
  }
  return slugs;
}

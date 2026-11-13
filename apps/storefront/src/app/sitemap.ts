import type { MetadataRoute } from "next";
import { getAllProductSlugs, getCategories } from "@/lib/server-api";
import { site } from "@/lib/site";

export default async function sitemap(): Promise<MetadataRoute.Sitemap> {
  const [categories, slugs] = await Promise.all([
    getCategories(),
    getAllProductSlugs(),
  ]);
  const base = site.url.replace(/\/$/, "");
  return [
    { url: `${base}/` },
    { url: `${base}/urunler` },
    ...categories.map((c) => ({
      url: `${base}/urunler?kategori=${encodeURIComponent(c.slug)}`,
    })),
    ...slugs.map((s) => ({ url: `${base}/urun/${encodeURIComponent(s)}` })),
  ];
}

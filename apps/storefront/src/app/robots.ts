import type { MetadataRoute } from "next";
import { site } from "@/lib/site";

// Üretimde ALLOW_INDEXING=1 verilmedikçe tüm site indekslemeye kapalıdır (geliştirme/test ortamı yanlışlıkla indekslenmesin).
export default function robots(): MetadataRoute.Robots {
  if (process.env.ALLOW_INDEXING !== "1") {
    return { rules: [{ userAgent: "*", disallow: "/" }] };
  }
  const base = site.url.replace(/\/$/, "");
  return {
    rules: [
      {
        userAgent: "*",
        allow: "/",
        disallow: [
          "/api/",
          "/sepet",
          "/odeme",
          "/siparis",
          "/hesap",
          "/giris",
          "/kayit",
          "/sifremi-unuttum",
        ],
      },
    ],
    sitemap: `${base}/sitemap.xml`,
  };
}

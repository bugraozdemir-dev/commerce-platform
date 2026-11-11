import type { Metadata } from "next";
import { Suspense } from "react";
import Link from "next/link";
import { notFound } from "next/navigation";
import { ProductBuy } from "@/components/catalog/product-buy";
import { ProductGallery } from "@/components/catalog/product-gallery";
import { getProduct } from "@/lib/server-api";
import { site } from "@/lib/site";

type Params = Promise<{ slug: string }>;

export async function generateMetadata({
  params,
}: {
  params: Params;
}): Promise<Metadata> {
  const { slug } = await params;
  const p = await getProduct(slug);
  if (!p) return { title: "Ürün bulunamadı" };
  const description = (p.description ?? site.description)
    .replace(/\s+/g, " ")
    .slice(0, 160);
  return {
    title: p.name,
    description,
    alternates: { canonical: `/urun/${p.slug}` },
    openGraph: {
      title: p.name,
      description,
      type: "website",
      images: p.images[0] ? [{ url: p.images[0].url }] : undefined,
    },
  };
}

async function Content({ params }: { params: Params }) {
  const { slug } = await params;
  const p = await getProduct(slug);
  if (!p) notFound();

  const lowest = Math.min(...p.variants.map((v) => v.priceMinor));
  const jsonLd = {
    "@context": "https://schema.org",
    "@type": "Product",
    name: p.name,
    description: p.description ?? undefined,
    sku: p.variants[0].sku,
    image: p.images.map((i) => `${site.url}${i.url}`),
    brand: p.brand ? { "@type": "Brand", name: p.brand } : undefined,
    offers: {
      "@type": "AggregateOffer",
      priceCurrency: p.variants[0].currency,
      lowPrice: (lowest / 100).toFixed(2),
      offerCount: p.variants.length,
      availability: p.variants.some((v) => v.inStock)
        ? "https://schema.org/InStock"
        : "https://schema.org/OutOfStock",
    },
  };

  return (
    <article className="space-y-8">
      {/* '<' kaçırılır: ürün metni script bloğunu kapatamasın */}
      <script
        type="application/ld+json"
        dangerouslySetInnerHTML={{
          __html: JSON.stringify(jsonLd).replace(/</g, "\\u003c"),
        }}
      />
      <nav aria-label="Konum" className="text-sm text-muted-foreground">
        <Link href="/urunler" className="hover:underline">
          Ürünler
        </Link>
        {p.categories[0] && (
          <>
            {" / "}
            <Link
              href={`/urunler?kategori=${p.categories[0].slug}`}
              className="hover:underline"
            >
              {p.categories[0].name}
            </Link>
          </>
        )}
      </nav>
      <div className="grid gap-8 md:grid-cols-2">
        <ProductGallery images={p.images} name={p.name} />
        <div className="space-y-5">
          <div className="space-y-1">
            {p.brand && (
              <Link
                href={`/urunler?marka=${p.brandSlug}`}
                className="text-sm uppercase tracking-wide text-muted-foreground hover:underline"
              >
                {p.brand}
              </Link>
            )}
            <h1 className="text-2xl font-bold tracking-tight sm:text-3xl">
              {p.name}
            </h1>
          </div>
          <ProductBuy variants={p.variants} />
        </div>
      </div>
      {p.description && (
        <section aria-labelledby="desc" className="max-w-3xl space-y-2">
          <h2 id="desc" className="text-lg font-semibold">
            Ürün açıklaması
          </h2>
          <p className="whitespace-pre-line text-muted-foreground">
            {p.description}
          </p>
        </section>
      )}
    </article>
  );
}

export default function ProductPage({ params }: { params: Params }) {
  return (
    <Suspense
      fallback={
        <div className="h-96 animate-pulse rounded-xl bg-muted" aria-hidden />
      }
    >
      <Content params={params} />
    </Suspense>
  );
}

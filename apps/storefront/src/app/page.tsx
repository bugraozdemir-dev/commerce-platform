import { Suspense } from "react";
import Link from "next/link";
import { GridSkeleton, ProductGrid } from "@/components/catalog/product-card";
import { getCategories, getProducts } from "@/lib/server-api";
import { site } from "@/lib/site";

async function Categories() {
  const top = (await getCategories()).filter((c) => c.parentId === null);
  if (top.length === 0) return null;
  return (
    <section aria-labelledby="cats" className="space-y-3">
      <h2 id="cats" className="text-xl font-semibold">
        Kategoriler
      </h2>
      <ul className="grid grid-cols-2 gap-3 sm:grid-cols-4">
        {top.map((c) => (
          <li key={c.id}>
            <Link
              href={`/urunler?kategori=${c.slug}`}
              className="flex h-20 items-center justify-center rounded-xl bg-secondary px-3 text-center font-medium hover:bg-accent"
            >
              {c.name}
            </Link>
          </li>
        ))}
      </ul>
    </section>
  );
}

async function Newest() {
  const page = await getProducts("size=8&sort=newest");
  if (!page || page.items.length === 0)
    return <p className="text-muted-foreground">Henüz ürün yok.</p>;
  return <ProductGrid products={page.items} />;
}

export default function HomePage() {
  return (
    <div className="space-y-10">
      <script
        type="application/ld+json"
        dangerouslySetInnerHTML={{
          __html: JSON.stringify({
            "@context": "https://schema.org",
            "@type": "WebSite",
            name: site.name,
            url: site.url,
            potentialAction: {
              "@type": "SearchAction",
              target: `${site.url}/urunler?q={search_term_string}`,
              "query-input": "required name=search_term_string",
            },
          }).replace(/</g, "\\u003c"),
        }}
      />
      <section className="rounded-2xl bg-primary px-6 py-12 text-primary-foreground sm:px-12 sm:py-16">
        <h1 className="max-w-xl text-3xl font-bold tracking-tight sm:text-4xl">
          {site.tagline}
        </h1>
        <p className="mt-3 max-w-xl text-primary-foreground/80">
          {site.description}
        </p>
        <Link
          href="/urunler"
          className="mt-6 inline-flex h-11 items-center rounded-lg bg-brand px-6 font-semibold text-brand-foreground hover:opacity-90"
        >
          Alışverişe başla
        </Link>
      </section>
      <Suspense fallback={null}>
        <Categories />
      </Suspense>
      <section aria-labelledby="newest" className="space-y-3">
        <h2 id="newest" className="text-xl font-semibold">
          Yeni gelenler
        </h2>
        <Suspense fallback={<GridSkeleton />}>
          <Newest />
        </Suspense>
      </section>
    </div>
  );
}

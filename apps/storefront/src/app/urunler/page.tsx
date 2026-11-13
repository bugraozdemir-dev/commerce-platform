import type { Metadata } from "next";
import { Suspense } from "react";
import Link from "next/link";
import { notFound } from "next/navigation";
import { GridSkeleton, ProductGrid } from "@/components/catalog/product-card";
import { activePath, buildTree, type CategoryNode } from "@/lib/category-tree";
import { getBrands, getCategories, getProducts } from "@/lib/server-api";
import { site } from "@/lib/site";

type SearchParams = Promise<Record<string, string | string[] | undefined>>;

const SORTS: Record<string, string> = {
  newest: "En yeni",
  price_asc: "Fiyat: düşükten yükseğe",
  price_desc: "Fiyat: yüksekten düşüğe",
  name: "Ada göre",
};
const PAGE_SIZE = 24;

const one = (v: string | string[] | undefined) =>
  (Array.isArray(v) ? v[0] : v)?.trim() || undefined;

export async function generateMetadata({
  searchParams,
}: {
  searchParams: SearchParams;
}): Promise<Metadata> {
  const sp = await searchParams;
  const slug = one(sp.kategori);
  const category = slug
    ? (await getCategories()).find((c) => c.slug === slug)
    : undefined;
  // Süzgeçli/aramalı/sayfalı adresler indekslenmez; yalnızca düz liste ve kategori adresleri.
  const filtered = ["marka", "q", "min", "max", "stok", "sirala", "sayfa"].some(
    (k) => one(sp[k]),
  );
  return {
    title: category ? category.name : "Ürünler",
    description: category
      ? `${category.name} kategorisindeki ürünleri inceleyin.`
      : site.description,
    alternates: {
      canonical: category ? `/urunler?kategori=${category.slug}` : "/urunler",
    },
    robots: filtered ? { index: false, follow: true } : undefined,
  };
}

// "250" ya da "250,50" (TL) -> kuruş; geçersizse undefined
function toMinor(v: string | undefined): number | undefined {
  if (!v) return undefined;
  const n = Number(v.replace(",", "."));
  return Number.isFinite(n) && n >= 0 && n < 10_000_000
    ? Math.round(n * 100)
    : undefined;
}

function href(
  current: Record<string, string | undefined>,
  changes: Record<string, string | undefined>,
) {
  const merged = { ...current, ...changes };
  const qs = new URLSearchParams();
  for (const [k, v] of Object.entries(merged)) if (v) qs.set(k, v);
  const text = qs.toString();
  return text ? `/urunler?${text}` : "/urunler";
}

function CategoryList({
  nodes,
  open,
  active,
  current,
}: {
  nodes: CategoryNode[];
  open: Set<string>;
  active?: string;
  current: Record<string, string | undefined>;
}) {
  return (
    <ul className="space-y-1">
      {nodes.map((n) => (
        <li key={n.id}>
          <Link
            href={href(current, { kategori: n.slug, sayfa: undefined })}
            className={`block rounded-md px-2 py-1 text-sm hover:bg-muted ${n.slug === active ? "bg-muted font-semibold" : ""}`}
          >
            {n.name}
          </Link>
          {n.children.length > 0 && open.has(n.slug) && (
            <div className="ml-3 mt-1 border-l pl-2">
              <CategoryList
                nodes={n.children}
                open={open}
                active={active}
                current={current}
              />
            </div>
          )}
        </li>
      ))}
    </ul>
  );
}

async function Results({ searchParams }: { searchParams: SearchParams }) {
  const sp = await searchParams;
  const current = {
    kategori: one(sp.kategori),
    marka: one(sp.marka),
    q: one(sp.q),
    min: one(sp.min),
    max: one(sp.max),
    stok: one(sp.stok) === "1" ? "1" : undefined,
    sirala:
      one(sp.sirala) && SORTS[one(sp.sirala)!] ? one(sp.sirala) : undefined,
  };
  const pageNo = Math.max(Number(one(sp.sayfa)) || 1, 1);

  const query = new URLSearchParams({
    size: String(PAGE_SIZE),
    page: String(pageNo - 1),
    sort: current.sirala ?? "newest",
  });
  if (current.kategori) query.set("category", current.kategori);
  if (current.marka) query.set("brand", current.marka);
  if (current.q) query.set("q", current.q);
  const min = toMinor(current.min);
  const max = toMinor(current.max);
  if (min !== undefined) query.set("minPrice", String(min));
  if (max !== undefined) query.set("maxPrice", String(max));
  if (current.stok) query.set("inStock", "true");

  const [categories, brands, result] = await Promise.all([
    getCategories(),
    getBrands(),
    getProducts(query.toString()),
  ]);
  if (!result) notFound(); // bilinmeyen/gizli kategori

  const tree = buildTree(categories);
  const open = activePath(categories, current.kategori);
  const activeCategory = categories.find((c) => c.slug === current.kategori);
  const title = current.q
    ? `"${current.q}" için sonuçlar`
    : (activeCategory?.name ?? "Tüm ürünler");

  return (
    <div className="grid gap-6 lg:grid-cols-[16rem_1fr]">
      <aside className="space-y-6">
        <form method="get" action="/urunler" className="space-y-4">
          {current.kategori && (
            <input type="hidden" name="kategori" value={current.kategori} />
          )}
          <div className="space-y-1">
            <label htmlFor="f-q" className="text-sm font-medium">
              Ara
            </label>
            <input
              id="f-q"
              name="q"
              defaultValue={current.q}
              className="h-9 w-full rounded-md border bg-background px-3 text-sm"
            />
          </div>
          <div className="space-y-1">
            <label htmlFor="f-marka" className="text-sm font-medium">
              Marka
            </label>
            <select
              id="f-marka"
              name="marka"
              defaultValue={current.marka ?? ""}
              className="h-9 w-full rounded-md border bg-background px-2 text-sm"
            >
              <option value="">Tümü</option>
              {brands.map((b) => (
                <option key={b.slug} value={b.slug}>
                  {b.name} ({b.productCount})
                </option>
              ))}
            </select>
          </div>
          <div className="space-y-1">
            <span className="text-sm font-medium">Fiyat (TL)</span>
            <div className="flex gap-2">
              <input
                name="min"
                inputMode="decimal"
                placeholder="En az"
                aria-label="En düşük fiyat"
                defaultValue={current.min}
                className="h-9 w-full rounded-md border bg-background px-3 text-sm"
              />
              <input
                name="max"
                inputMode="decimal"
                placeholder="En çok"
                aria-label="En yüksek fiyat"
                defaultValue={current.max}
                className="h-9 w-full rounded-md border bg-background px-3 text-sm"
              />
            </div>
          </div>
          <div className="space-y-1">
            <label htmlFor="f-sirala" className="text-sm font-medium">
              Sıralama
            </label>
            <select
              id="f-sirala"
              name="sirala"
              defaultValue={current.sirala ?? "newest"}
              className="h-9 w-full rounded-md border bg-background px-2 text-sm"
            >
              {Object.entries(SORTS).map(([v, text]) => (
                <option key={v} value={v}>
                  {text}
                </option>
              ))}
            </select>
          </div>
          <label className="flex items-center gap-2 text-sm">
            <input
              type="checkbox"
              name="stok"
              value="1"
              defaultChecked={!!current.stok}
              className="size-4"
            />{" "}
            Yalnızca stokta olanlar
          </label>
          <div className="flex gap-2">
            <button
              type="submit"
              className="h-9 flex-1 rounded-md bg-primary px-3 text-sm font-medium text-primary-foreground"
            >
              Uygula
            </button>
            <Link
              href={href({}, { kategori: current.kategori })}
              className="inline-flex h-9 items-center rounded-md border px-3 text-sm hover:bg-muted"
            >
              Temizle
            </Link>
          </div>
        </form>

        {tree.length > 0 && (
          <nav aria-label="Kategori ağacı" className="space-y-2">
            <p className="text-sm font-medium">Kategoriler</p>
            <CategoryList
              nodes={tree}
              open={open}
              active={current.kategori}
              current={current}
            />
            {current.kategori && (
              <Link
                href={href(current, { kategori: undefined, sayfa: undefined })}
                className="text-sm text-muted-foreground underline"
              >
                Kategori seçimini kaldır
              </Link>
            )}
          </nav>
        )}
      </aside>

      <section aria-labelledby="results-title" className="space-y-4">
        <div className="flex flex-wrap items-baseline justify-between gap-2">
          <h1 id="results-title" className="text-2xl font-semibold">
            {title}
          </h1>
          <p className="text-sm text-muted-foreground">
            {result.totalElements} ürün
          </p>
        </div>
        {result.items.length === 0 ? (
          <div className="rounded-xl border border-dashed p-10 text-center text-muted-foreground">
            Aramanızla eşleşen ürün bulunamadı. Süzgeçleri gevşetmeyi deneyin.
          </div>
        ) : (
          <ProductGrid products={result.items} />
        )}
        {result.totalPages > 1 && (
          <nav
            aria-label="Sayfalar"
            className="flex items-center justify-between pt-4 text-sm"
          >
            {pageNo > 1 ? (
              <Link
                href={href(current, { sayfa: String(pageNo - 1) })}
                className="rounded-md border px-3 py-1.5 hover:bg-muted"
              >
                ← Önceki
              </Link>
            ) : (
              <span />
            )}
            <span className="text-muted-foreground">
              Sayfa {pageNo} / {result.totalPages}
            </span>
            {pageNo < result.totalPages ? (
              <Link
                href={href(current, { sayfa: String(pageNo + 1) })}
                className="rounded-md border px-3 py-1.5 hover:bg-muted"
              >
                Sonraki →
              </Link>
            ) : (
              <span />
            )}
          </nav>
        )}
      </section>
    </div>
  );
}

export default function ProductsPage({
  searchParams,
}: {
  searchParams: SearchParams;
}) {
  return (
    <Suspense fallback={<GridSkeleton />}>
      <Results searchParams={searchParams} />
    </Suspense>
  );
}

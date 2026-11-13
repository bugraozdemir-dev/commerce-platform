import { Suspense } from "react";
import Link from "next/link";
import { Search } from "lucide-react";
import { CartButton } from "@/components/layout/cart-button";
import { getCategories } from "@/lib/server-api";
import { site } from "@/lib/site";
import { AccountButton } from "./account-button";

async function TopCategories() {
  const categories = (await getCategories()).filter((c) => c.parentId === null);
  return (
    <>
      {categories.map((c) => (
        <Link
          key={c.id}
          href={`/urunler?kategori=${c.slug}`}
          className="whitespace-nowrap rounded-full px-3 py-1.5 text-sm hover:bg-muted"
        >
          {c.name}
        </Link>
      ))}
    </>
  );
}

export function SiteHeader() {
  return (
    <header className="sticky top-0 z-40 border-b bg-background/95 backdrop-blur">
      <div className="mx-auto flex max-w-7xl items-center gap-3 px-4 py-3 sm:px-6">
        <Link
          href="/"
          className="text-xl font-bold tracking-tight text-primary"
        >
          {site.name}
        </Link>
        <form
          action="/urunler"
          method="get"
          role="search"
          className="relative mx-2 hidden flex-1 sm:block"
        >
          <label htmlFor="header-search" className="sr-only">
            Ürün ara
          </label>
          <input
            id="header-search"
            name="q"
            type="search"
            placeholder="Ürün ara"
            className="h-10 w-full rounded-full border bg-muted/50 pl-4 pr-10 text-sm outline-none focus:border-ring focus:bg-background"
          />
          <button
            type="submit"
            aria-label="Ara"
            className="absolute right-1 top-1 flex size-8 items-center justify-center rounded-full hover:bg-muted"
          >
            <Search className="size-4" />
          </button>
        </form>
        <div className="ml-auto flex items-center gap-1 sm:ml-0">
          <Link
            href="/urunler?q="
            aria-label="Ara"
            className="inline-flex size-10 items-center justify-center rounded-full hover:bg-muted sm:hidden"
          >
            <Search className="size-5" />
          </Link>
          <AccountButton />
          <CartButton />
        </div>
      </div>
      <nav
        aria-label="Kategoriler"
        className="mx-auto flex max-w-7xl gap-1 overflow-x-auto px-4 pb-2 sm:px-6"
      >
        <Link
          href="/urunler"
          className="whitespace-nowrap rounded-full px-3 py-1.5 text-sm font-medium hover:bg-muted"
        >
          Tüm ürünler
        </Link>
        <Suspense fallback={null}>
          <TopCategories />
        </Suspense>
      </nav>
    </header>
  );
}

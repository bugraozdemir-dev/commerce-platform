import Link from "next/link";
import { ImageOff } from "lucide-react";
import { discountPercent, formatMinor } from "@/lib/format";
import type { ProductCardData } from "@/lib/types";

export function ProductCard({ product: p }: { product: ProductCardData }) {
  const off = discountPercent(p.priceMinor, p.compareAtPriceMinor);
  return (
    <Link href={`/urun/${p.slug}`} className="group flex flex-col gap-2">
      <div className="relative aspect-square overflow-hidden rounded-xl bg-muted">
        {p.imageUrl ? (
          // eslint-disable-next-line @next/next/no-img-element
          <img
            src={p.imageUrl}
            alt={p.imageAlt ?? p.name}
            loading="lazy"
            className="size-full object-cover transition-transform duration-300 group-hover:scale-105"
          />
        ) : (
          <div className="flex size-full items-center justify-center text-muted-foreground">
            <ImageOff className="size-8" aria-label="Görsel yok" />
          </div>
        )}
        {off !== null && (
          <span className="absolute left-2 top-2 rounded-full bg-brand px-2 py-0.5 text-xs font-semibold text-brand-foreground">
            %{off}
          </span>
        )}
        {!p.inStock && (
          <span className="absolute bottom-2 left-2 rounded-full bg-background/90 px-2 py-0.5 text-xs">
            Tükendi
          </span>
        )}
      </div>
      <div className="space-y-0.5">
        {p.brand && (
          <p className="text-xs uppercase tracking-wide text-muted-foreground">
            {p.brand}
          </p>
        )}
        <p className="line-clamp-2 text-sm font-medium group-hover:underline">
          {p.name}
        </p>
        <p className="flex items-baseline gap-2">
          <span className="font-semibold">
            {formatMinor(p.priceMinor, p.currency)}
          </span>
          {p.compareAtPriceMinor && (
            <span className="text-xs text-muted-foreground line-through">
              {formatMinor(p.compareAtPriceMinor, p.currency)}
            </span>
          )}
        </p>
      </div>
    </Link>
  );
}

export function ProductGrid({ products }: { products: ProductCardData[] }) {
  return (
    <ul className="grid grid-cols-2 gap-x-3 gap-y-6 sm:grid-cols-3 lg:grid-cols-4">
      {products.map((p) => (
        <li key={p.id}>
          <ProductCard product={p} />
        </li>
      ))}
    </ul>
  );
}

export function GridSkeleton({ count = 8 }: { count?: number }) {
  return (
    <ul
      className="grid grid-cols-2 gap-x-3 gap-y-6 sm:grid-cols-3 lg:grid-cols-4"
      aria-hidden
    >
      {Array.from({ length: count }, (_, i) => (
        <li key={i} className="space-y-2">
          <div className="aspect-square animate-pulse rounded-xl bg-muted" />
          <div className="h-3 w-3/4 animate-pulse rounded bg-muted" />
          <div className="h-3 w-1/3 animate-pulse rounded bg-muted" />
        </li>
      ))}
    </ul>
  );
}

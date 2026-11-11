"use client";

import Link from "next/link";
import { ShoppingBag } from "lucide-react";
import { useCart } from "@/hooks/use-cart";

export function CartButton() {
  const { data } = useCart();
  const count = data?.itemCount ?? 0;
  return (
    <Link
      href="/sepet"
      aria-label={count > 0 ? `Sepet, ${count} ürün` : "Sepet"}
      className="relative inline-flex size-10 items-center justify-center rounded-full hover:bg-muted"
    >
      <ShoppingBag className="size-5" />
      {count > 0 && (
        <span className="absolute -right-0.5 -top-0.5 flex min-w-5 items-center justify-center rounded-full bg-brand px-1 text-xs font-semibold text-brand-foreground">
          {count}
        </span>
      )}
    </Link>
  );
}

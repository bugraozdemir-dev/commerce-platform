"use client";

import { useState } from "react";
import { ApiError } from "@/lib/api";
import { discountPercent, formatMinor } from "@/lib/format";
import { useAddToCart } from "@/hooks/use-cart";
import type { VariantItem } from "@/lib/types";
import { Button } from "@/components/ui/button";

const label = (v: VariantItem) => Object.values(v.attributes).join(" / ") || v.name;

export function ProductBuy({ variants }: { variants: VariantItem[] }) {
  const [selectedId, setSelectedId] = useState(() => (variants.find((v) => v.inStock) ?? variants[0]).id);
  const [quantity, setQuantity] = useState(1);
  const [message, setMessage] = useState<{ kind: "ok" | "error"; text: string } | null>(null);
  const add = useAddToCart();

  const variant = variants.find((v) => v.id === selectedId) ?? variants[0];
  const off = discountPercent(variant.priceMinor, variant.compareAtPriceMinor);

  return (
    <div className="space-y-5">
      <div className="flex items-baseline gap-3">
        <span className="text-3xl font-bold">{formatMinor(variant.priceMinor, variant.currency)}</span>
        {variant.compareAtPriceMinor && <span className="text-muted-foreground line-through">{formatMinor(variant.compareAtPriceMinor, variant.currency)}</span>}
        {off !== null && <span className="rounded-full bg-brand px-2 py-0.5 text-sm font-semibold text-brand-foreground">%{off} indirim</span>}
      </div>
      <p className="text-sm text-muted-foreground">KDV dahil. Kargo ücreti ödeme adımında gösterilir.</p>

      {variants.length > 1 && (
        <fieldset className="space-y-2">
          <legend className="text-sm font-medium">Seçenek</legend>
          <div className="flex flex-wrap gap-2">
            {variants.map((v) => (
              <button
                key={v.id}
                type="button"
                aria-pressed={v.id === selectedId}
                onClick={() => {
                  setSelectedId(v.id);
                  setMessage(null);
                }}
                className={`rounded-lg border px-3 py-1.5 text-sm ${v.id === selectedId ? "border-primary bg-primary text-primary-foreground" : "hover:bg-muted"} ${!v.inStock ? "opacity-50" : ""}`}
              >
                {label(v)}
              </button>
            ))}
          </div>
        </fieldset>
      )}

      <p role="status" className={`text-sm ${variant.inStock ? (variant.lowStock ? "text-amber-600" : "text-green-700") : "text-destructive"}`}>
        {variant.inStock ? (variant.lowStock ? "Stokta az kaldı" : "Stokta var") : "Tükendi"}
      </p>

      <div className="flex items-center gap-3">
        <label htmlFor="qty" className="sr-only">
          Adet
        </label>
        <select
          id="qty"
          value={quantity}
          disabled={!variant.inStock}
          onChange={(e) => setQuantity(Number(e.target.value))}
          className="h-10 rounded-lg border bg-background px-3 text-sm"
        >
          {Array.from({ length: 10 }, (_, i) => i + 1).map((n) => (
            <option key={n} value={n}>
              {n}
            </option>
          ))}
        </select>
        <Button
          size="lg"
          className="h-10 flex-1 text-base"
          disabled={!variant.inStock || add.isPending}
          onClick={() => {
            setMessage(null);
            add.mutate(
              { variantId: variant.id, quantity },
              {
                onSuccess: () => setMessage({ kind: "ok", text: "Ürün sepetinize eklendi." }),
                onError: (e) => setMessage({ kind: "error", text: e instanceof ApiError ? e.message : "Bağlantı hatası. Lütfen tekrar deneyin." }),
              },
            );
          }}
        >
          {add.isPending ? "Ekleniyor..." : variant.inStock ? "Sepete ekle" : "Tükendi"}
        </Button>
      </div>
      {message && (
        <p role={message.kind === "error" ? "alert" : "status"} className={`text-sm ${message.kind === "error" ? "text-destructive" : "text-green-700"}`}>
          {message.text}
        </p>
      )}
    </div>
  );
}
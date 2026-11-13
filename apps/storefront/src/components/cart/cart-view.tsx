"use client";

import { useState } from "react";
import Link from "next/link";
import { ApiError } from "@/lib/api";
import { formatMinor } from "@/lib/format";
import { cartIssueLabels } from "@/lib/labels";
import { useCart, useRemoveFromCart, useSetQuantity } from "@/hooks/use-cart";
import type { CartLine } from "@/lib/types";
import { Button } from "@/components/ui/button";

function Line({
  line,
  onError,
}: {
  line: CartLine;
  onError: (m: string | null) => void;
}) {
  const setQty = useSetQuantity();
  const remove = useRemoveFromCart();
  const busy = setQty.isPending || remove.isPending;
  const max = Math.max(line.quantity, Math.min(line.availableQuantity, 20));
  const detail = Object.values(line.attributes).join(" / ") || line.variantName;
  const fail = (e: unknown) =>
    onError(
      e instanceof ApiError
        ? e.message
        : "Bağlantı hatası. Lütfen tekrar deneyin.",
    );

  return (
    <li className="flex flex-wrap items-center gap-x-4 gap-y-2 py-4">
      <div className="min-w-0 flex-1">
        <Link
          href={`/urun/${line.productSlug}`}
          className="line-clamp-2 font-medium hover:underline"
        >
          {line.productName}
        </Link>
        <p className="text-sm text-muted-foreground">{detail}</p>
        {line.issue && (
          <p role="alert" className="text-sm text-destructive">
            {cartIssueLabels[line.issue] ?? line.issue}
            {line.issue === "INSUFFICIENT_STOCK" &&
              ` (en fazla ${line.availableQuantity})`}
          </p>
        )}
      </div>
      <div className="flex items-center gap-3">
        <label className="sr-only" htmlFor={`q-${line.variantId}`}>
          {line.productName} adedi
        </label>
        <select
          id={`q-${line.variantId}`}
          value={line.quantity}
          disabled={busy || line.issue === "UNAVAILABLE"}
          onChange={(e) => {
            onError(null);
            setQty.mutate(
              { variantId: line.variantId, quantity: Number(e.target.value) },
              { onError: fail },
            );
          }}
          className="h-9 rounded-lg border bg-background px-2 text-sm"
        >
          {Array.from({ length: max }, (_, i) => i + 1).map((n) => (
            <option key={n} value={n}>
              {n}
            </option>
          ))}
        </select>
        <p className="w-24 text-right font-semibold">
          {formatMinor(line.lineTotalMinor)}
        </p>
        <Button
          variant="ghost"
          size="sm"
          disabled={busy}
          onClick={() => {
            onError(null);
            remove.mutate(line.variantId, { onError: fail });
          }}
        >
          Kaldır
        </Button>
      </div>
    </li>
  );
}

export function CartView() {
  const { data, isPending, error } = useCart();
  const [message, setMessage] = useState<string | null>(null);

  if (isPending)
    return (
      <div className="h-48 animate-pulse rounded-xl bg-muted" aria-hidden />
    );
  if (error || !data)
    return <p role="alert">Sepet yüklenemedi. Lütfen sayfayı yenileyin.</p>;
  if (data.items.length === 0) {
    return (
      <div className="space-y-4 rounded-xl border border-dashed p-10 text-center">
        <p className="text-muted-foreground">Sepetiniz boş.</p>
        <Link
          href="/urunler"
          className="inline-flex h-10 items-center rounded-lg bg-primary px-5 text-primary-foreground"
        >
          Alışverişe başla
        </Link>
      </div>
    );
  }

  return (
    <div className="grid gap-8 lg:grid-cols-[1fr_20rem]">
      <div>
        <ul className="divide-y border-y">
          {data.items.map((l) => (
            <Line key={l.variantId} line={l} onError={setMessage} />
          ))}
        </ul>
        {message && (
          <p role="alert" className="mt-3 text-sm text-destructive">
            {message}
          </p>
        )}
      </div>
      <aside className="h-fit space-y-4 rounded-xl border p-5">
        <h2 className="text-lg font-semibold">Sipariş özeti</h2>
        <p className="flex justify-between">
          <span>Ara toplam ({data.itemCount} ürün)</span>
          <strong>{formatMinor(data.subtotalMinor, data.currency)}</strong>
        </p>
        <p className="text-sm text-muted-foreground">
          KDV dahil. Kargo ücreti, indirim ve kupon ödeme adımında hesaplanır.
        </p>
        {data.hasIssues && (
          <p className="text-sm text-destructive">
            Devam etmek için sorunlu ürünleri düzeltin ya da kaldırın.
          </p>
        )}
        {data.hasIssues ? (
          <Button className="h-11 w-full" disabled>
            Ödemeye geç
          </Button>
        ) : (
          <Link
            href="/odeme"
            className="inline-flex h-11 w-full items-center justify-center rounded-lg bg-primary font-medium text-primary-foreground hover:opacity-90"
          >
            Ödemeye geç
          </Link>
        )}
      </aside>
    </div>
  );
}

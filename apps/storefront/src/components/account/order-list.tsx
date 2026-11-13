"use client";

import { useState } from "react";
import Link from "next/link";
import { keepPreviousData, useQuery } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { formatMinor } from "@/lib/format";
import { orderStatusLabels } from "@/lib/labels";
import type { OrderSummaryData, PageResult } from "@/lib/types";
import { Button } from "@/components/ui/button";

export function OrderList() {
  const [page, setPage] = useState(0);
  const orders = useQuery({
    queryKey: ["my-orders", page],
    queryFn: () =>
      api<PageResult<OrderSummaryData>>(`/me/orders?page=${page}&size=10`),
    placeholderData: keepPreviousData,
  });

  if (orders.isPending)
    return (
      <div className="h-32 animate-pulse rounded-xl bg-muted" aria-hidden />
    );
  if (orders.error)
    return (
      <p role="alert">Siparişler yüklenemedi. Lütfen sayfayı yenileyin.</p>
    );
  const data = orders.data;
  if (data.items.length === 0) {
    return (
      <div className="space-y-3 rounded-xl border border-dashed p-8 text-center">
        <p className="text-muted-foreground">Henüz siparişiniz yok.</p>
        <Link href="/urunler" className="underline">
          Alışverişe başla
        </Link>
      </div>
    );
  }
  return (
    <div className="max-w-3xl space-y-4">
      <ul className="divide-y rounded-xl border">
        {data.items.map((o) => (
          <li key={o.orderNumber}>
            <Link
              href={`/hesap/siparisler/${o.orderNumber}`}
              className="flex flex-wrap items-center justify-between gap-2 p-4 hover:bg-muted/50"
            >
              <span>
                <span className="block font-mono font-medium">
                  {o.orderNumber}
                </span>
                <span className="block text-sm text-muted-foreground">
                  {new Date(o.createdAt).toLocaleDateString("tr-TR")} ·{" "}
                  {o.itemCount} ürün
                </span>
              </span>
              <span className="text-right">
                <span className="block font-semibold">
                  {formatMinor(o.totalMinor, o.currency)}
                </span>
                <span className="block text-sm">
                  {orderStatusLabels[o.status] ?? o.status}
                </span>
              </span>
            </Link>
          </li>
        ))}
      </ul>
      {data.totalPages > 1 && (
        <div className="flex items-center justify-between text-sm">
          <Button
            variant="outline"
            size="sm"
            disabled={page === 0}
            onClick={() => setPage((p) => p - 1)}
          >
            ← Önceki
          </Button>
          <span className="text-muted-foreground">
            Sayfa {data.page + 1} / {data.totalPages}
          </span>
          <Button
            variant="outline"
            size="sm"
            disabled={page + 1 >= data.totalPages}
            onClick={() => setPage((p) => p + 1)}
          >
            Sonraki →
          </Button>
        </div>
      )}
    </div>
  );
}

"use client";

import { useState } from "react";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { api, ApiError } from "@/lib/api";
import { invalidateOrder } from "@/lib/order-queries";
import type { Shipment, ShippableItem } from "@/lib/types";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";

export function ShipmentForm({
  orderNumber,
  items,
  onDone,
}: {
  orderNumber: string;
  items: ShippableItem[];
  onDone: () => void;
}) {
  const queryClient = useQueryClient();
  const [key, setKey] = useState(() => crypto.randomUUID());
  const [qty, setQty] = useState<Record<string, string>>({});
  const [error, setError] = useState<string | null>(null);
  const [uncertain, setUncertain] = useState(false);

  const rows = items.map((item) => {
    const raw = (qty[item.orderItemId] ?? "").trim();
    const wanted = raw === "" ? 0 : Number(raw);
    const valid =
      raw === "" ||
      (Number.isInteger(wanted) && wanted >= 1 && wanted <= item.shippable);
    return { item, wanted, valid };
  });
  const lines = rows
    .filter((r) => r.valid && r.wanted > 0)
    .map((r) => ({ orderItemId: r.item.orderItemId, quantity: r.wanted }));

  const mutation = useMutation({
    mutationFn: () =>
      api<Shipment>(`/orders/${orderNumber}/shipments`, {
        method: "POST",
        headers: { "Idempotency-Key": key },
        body: { lines },
      }),
    onSuccess: (shipment) => {
      invalidateOrder(queryClient, orderNumber);
      if (shipment.status === "REQUESTED") {
        // Kargodan yanıt alınamadı: aynı anahtarla devam edilir, form kilitlenir (farklı bir gönderi gitmesin).
        setUncertain(true);
        setError(null);
      } else if (shipment.status === "CANCELLED") {
        setKey(crypto.randomUUID()); // reddedilen gönderi için yeniden deneme yeni anahtar ister
        setError(
          `Kargo firması gönderiyi reddetti (${shipment.failureCode ?? "bilinmeyen neden"}). Adresi kontrol edip yeniden deneyebilirsiniz.`,
        );
      } else {
        onDone();
      }
    },
    onError: (e) =>
      setError(
        e instanceof ApiError
          ? e.message
          : "Bağlantı hatası. Lütfen tekrar deneyin.",
      ),
  });
  const locked = uncertain || mutation.isPending;

  return (
    <div className="space-y-4">
      <p className="text-sm text-muted-foreground">
        Gönderi oluşunca sipariş &quot;Hazırlanıyor&quot; olur ve
        iptal/iade-iptal kapanır. Stok, kargo ürünü teslim alınca düşer.
        Gönderilebilir adetler sunucudan gelir.
      </p>
      <div className="space-y-2">
        {rows.map(({ item, valid }) => (
          <div
            key={item.orderItemId}
            className="grid grid-cols-[1fr_auto] items-center gap-3 rounded-md border p-3"
          >
            <div>
              <div className="text-sm font-medium">{item.productName}</div>
              <div className="text-xs text-muted-foreground">
                {item.variantName} ·{" "}
                <span className="font-mono">{item.sku}</span> · Sipariş{" "}
                {item.ordered} · İade {item.refunded} · Gönderide{" "}
                {item.inShipments} ·{" "}
                <strong>Gönderilebilir {item.shippable}</strong>
              </div>
            </div>
            <div className="w-28">
              <Label htmlFor={`ship-${item.orderItemId}`} className="sr-only">
                {item.productName} gönderi adedi
              </Label>
              <Input
                id={`ship-${item.orderItemId}`}
                inputMode="numeric"
                placeholder={item.shippable > 0 ? `0-${item.shippable}` : "—"}
                disabled={locked || item.shippable <= 0}
                aria-invalid={!valid}
                value={qty[item.orderItemId] ?? ""}
                onChange={(e) =>
                  setQty((s) => ({ ...s, [item.orderItemId]: e.target.value }))
                }
              />
              {!valid && (
                <p className="mt-1 text-xs text-destructive">
                  1-{item.shippable} arası
                </p>
              )}
            </div>
          </div>
        ))}
      </div>

      {uncertain && (
        <p
          role="status"
          className="rounded-md border border-amber-500/50 p-3 text-sm"
        >
          Kargo firmasından yanıt alınamadı; gönderi kaydedildi. Aynı isteği
          tekrar göndermek güvenlidir (aynı gönderi döner, ikincisi oluşmaz).
          Pencereyi kapatırsanız gönderiyi listeden iptal edip yeniden
          başlatabilirsiniz; önce kargo firmasında oluşup oluşmadığını kontrol
          edin.
        </p>
      )}
      {error && (
        <p role="alert" className="text-sm text-destructive">
          {error}
        </p>
      )}
      <div className="flex justify-end gap-2">
        <Button type="button" variant="outline" onClick={onDone}>
          Kapat
        </Button>
        <Button
          type="button"
          disabled={
            mutation.isPending ||
            (!uncertain && (lines.length === 0 || rows.some((r) => !r.valid)))
          }
          onClick={() => mutation.mutate()}
        >
          {mutation.isPending
            ? "Gönderiliyor..."
            : uncertain
              ? "Aynı isteği tekrar dene"
              : "Gönderi oluştur"}
        </Button>
      </div>
    </div>
  );
}

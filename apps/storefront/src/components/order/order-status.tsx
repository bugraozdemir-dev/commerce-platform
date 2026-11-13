"use client";

import { useState } from "react";
import Link from "next/link";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api, ApiError } from "@/lib/api";
import { formatMinor } from "@/lib/format";
import { orderStatusLabels } from "@/lib/labels";
import { useOrderToken } from "@/lib/order-token";
import { paymentTarget } from "@/lib/payment";
import { useMe } from "@/hooks/use-me";
import type { OrderViewData, PaymentViewData } from "@/lib/types";
import { Button } from "@/components/ui/button";
import { ShipmentTracking } from "@/components/order/shipment-tracking";

type Source = "guest" | "customer" | "pending" | "none";

export function OrderStatus({
  number,
  mode,
}: {
  number: string;
  mode: "auto" | "customer";
}) {
  const queryClient = useQueryClient();
  const token = useOrderToken(number);
  const me = useMe();
  const [key, setKey] = useState(() => crypto.randomUUID());
  const [message, setMessage] = useState<string | null>(null);

  // Misafir anahtarı varsa misafir, yoksa girişliyse müşteri olarak okunur.
  const source: Source =
    mode === "customer"
      ? me.isPending
        ? "pending"
        : me.data
          ? "customer"
          : "none"
      : token === undefined
        ? "pending"
        : token
          ? "guest"
          : me.isPending
            ? "pending"
            : me.data
              ? "customer"
              : "none";
  const mine = `/me/orders/${number}`;

  const order = useQuery({
    queryKey: ["order", number, source],
    queryFn: () =>
      source === "customer"
        ? api<OrderViewData>(mine)
        : api<OrderViewData>("/orders/lookup", {
            method: "POST",
            body: { orderNumber: number, token },
          }),
    enabled: source === "guest" || source === "customer",
    // Ödeme sürerken (iptal edilemez, hâlâ ödeme bekliyor) sonuç gelene kadar yenile.
    refetchInterval: (q) =>
      q.state.data?.status === "PENDING_PAYMENT" && !q.state.data.cancellable
        ? 4000
        : false,
  });

  const pay = useMutation({
    mutationFn: () =>
      source === "customer"
        ? api<PaymentViewData>(`${mine}/payments`, {
            method: "POST",
            headers: { "Idempotency-Key": key },
          })
        : api<PaymentViewData>("/orders/payments", {
            method: "POST",
            headers: { "Idempotency-Key": key },
            body: { orderNumber: number, token },
          }),
    onSuccess: (p) => {
      queryClient.invalidateQueries({ queryKey: ["order", number] });
      if (p.status === "FAILED" || p.status === "CANCELLED") {
        setKey(crypto.randomUUID()); // sonuçlanmış denemenin ardından yeni deneme yeni anahtar ister
        setMessage("Ödeme başlatılamadı. Lütfen tekrar deneyin.");
        return;
      }
      const target = paymentTarget(p);
      if (target.kind === "redirect") window.location.assign(target.url);
      else
        setMessage(
          p.status === "INITIATED"
            ? "Ödeme sağlayıcısından yanıt alınamadı. Aynı düğmeyle tekrar deneyebilirsiniz; ikinci ödeme oluşmaz."
            : null,
        );
    },
    onError: (e) =>
      setMessage(
        e instanceof ApiError
          ? e.message
          : "Bağlantı hatası. Lütfen tekrar deneyin.",
      ),
  });

  const cancel = useMutation({
    mutationFn: () =>
      source === "customer"
        ? api<OrderViewData>(`${mine}/cancel`, { method: "POST" })
        : api<OrderViewData>("/orders/cancel", {
            method: "POST",
            body: { orderNumber: number, token },
          }),
    onSuccess: () =>
      queryClient.invalidateQueries({ queryKey: ["order", number] }),
    onError: (e) =>
      setMessage(
        e instanceof ApiError
          ? e.message
          : "Bağlantı hatası. Lütfen tekrar deneyin.",
      ),
  });

  if (source === "pending" || (order.isPending && source !== "none"))
    return (
      <div className="h-48 animate-pulse rounded-xl bg-muted" aria-hidden />
    );
  if (source === "none") {
    return (
      <p role="alert" className="rounded-xl border p-6">
        {mode === "customer"
          ? "Bu siparişi görmek için giriş yapmalısınız. "
          : "Bu siparişi görüntülemek için e-postanızdaki bağlantıyı kullanın ya da giriş yapın. "}
        <Link
          href={`/giris?devam=${encodeURIComponent(mode === "customer" ? `/hesap/siparisler/${number}` : `/odeme/sonuc?order=${number}`)}`}
          className="underline"
        >
          Giriş yap
        </Link>
      </p>
    );
  }
  if (order.error || !order.data) {
    return (
      <p role="alert" className="rounded-xl border p-6">
        {order.error instanceof ApiError && order.error.status === 404
          ? "Sipariş bulunamadı."
          : "Sipariş yüklenemedi. Lütfen sayfayı yenileyin."}
      </p>
    );
  }

  const o = order.data;
  const awaiting = o.status === "PENDING_PAYMENT";
  const processing = awaiting && !o.cancellable;
  const a = o.shippingAddress;

  return (
    <div className="space-y-6">
      <div className="space-y-1">
        <h1 className="text-2xl font-semibold">Sipariş {o.orderNumber}</h1>
        <p className="font-medium">{orderStatusLabels[o.status] ?? o.status}</p>
      </div>

      {o.status === "CONFIRMED" && (
        <p
          role="status"
          className="rounded-xl border border-green-600/40 bg-green-50 p-4 text-green-900"
        >
          Ödemeniz alındı. Sipariş bilgileri {o.contactEmail} adresine
          gönderildi.
        </p>
      )}
      {o.status === "CANCELLED" && (
        <p className="rounded-xl border p-4">Bu sipariş iptal edildi.</p>
      )}
      {processing && (
        <div
          role="status"
          className="space-y-1 rounded-xl border border-amber-500/50 p-4 text-sm"
        >
          <p>Ödemeniz işleniyor. Bu sayfa sonucu kendiliğinden gösterecek.</p>
          {process.env.NODE_ENV !== "production" && (
            <p className="text-muted-foreground">
              Geliştirme: sahte (sandbox) ödemeyi yönetim panelindeki Sandbox
              ekranından tamamlayın.
            </p>
          )}
        </div>
      )}
      {awaiting && o.cancellable && (
        <div className="space-y-3 rounded-xl border p-4">
          <p>
            Ödemeniz henüz tamamlanmadı.
            {o.paymentDeadline &&
              ` ${new Date(o.paymentDeadline).toLocaleString("tr-TR", { dateStyle: "short", timeStyle: "short" })} tarihine kadar tamamlamazsanız sipariş iptal edilir.`}
          </p>
          <div className="flex flex-wrap gap-2">
            <Button
              className="h-10"
              disabled={pay.isPending}
              onClick={() => {
                setMessage(null);
                pay.mutate();
              }}
            >
              {pay.isPending ? "Başlatılıyor..." : "Ödemeyi tamamla"}
            </Button>
            <Button
              variant="outline"
              className="h-10"
              disabled={cancel.isPending}
              onClick={() => cancel.mutate()}
            >
              Siparişi iptal et
            </Button>
          </div>
        </div>
      )}
      {message && (
        <p role="alert" className="text-sm text-destructive">
          {message}
        </p>
      )}

      <section aria-labelledby="o-items" className="space-y-2">
        <h2 id="o-items" className="text-lg font-semibold">
          Ürünler
        </h2>
        <ul className="divide-y border-y">
          {o.items.map((i, idx) => (
            <li key={idx} className="flex justify-between gap-3 py-3 text-sm">
              <span>
                {i.quantity} × {i.productName}
                <span className="block text-muted-foreground">
                  {i.variantName}
                </span>
              </span>
              <span className="shrink-0">
                {formatMinor(i.lineTotalMinor, o.totals.currency)}
              </span>
            </li>
          ))}
        </ul>
        <dl className="ml-auto max-w-xs space-y-1 text-sm">
          <div className="flex justify-between">
            <dt>Ara toplam</dt>
            <dd>
              {formatMinor(o.totals.itemsSubtotalMinor, o.totals.currency)}
            </dd>
          </div>
          {o.discounts.map((d, idx) => (
            <div key={idx} className="flex justify-between text-green-700">
              <dt>İndirim: {d.name}</dt>
              <dd>-{formatMinor(d.discountMinor, o.totals.currency)}</dd>
            </div>
          ))}
          <div className="flex justify-between">
            <dt>Kargo ({o.shipping.name})</dt>
            <dd>
              {o.totals.shippingMinor === 0
                ? "Ücretsiz"
                : formatMinor(o.totals.shippingMinor, o.totals.currency)}
            </dd>
          </div>
          <div className="flex justify-between border-t pt-1 text-base font-bold">
            <dt>Toplam</dt>
            <dd>{formatMinor(o.totals.totalMinor, o.totals.currency)}</dd>
          </div>
        </dl>
      </section>

      <section aria-labelledby="o-addr" className="space-y-1 text-sm">
        <h2 id="o-addr" className="text-lg font-semibold">
          Teslimat adresi
        </h2>
        <p>
          {a.recipientName} · {a.phone}
        </p>
        <p>
          {a.addressLine}
          {a.neighborhood ? `, ${a.neighborhood}` : ""}
        </p>
        <p>
          {a.district} / {a.province} {a.postalCode ?? ""}
        </p>
      </section>
      {o.status !== "PENDING_PAYMENT" && o.status !== "CANCELLED" && (
        <ShipmentTracking
          number={number}
          source={source === "customer" ? "customer" : "guest"}
          token={token ?? null}
        />
      )}
      <Link href="/urunler" className="inline-block text-sm underline">
        Alışverişe devam et
      </Link>
    </div>
  );
}

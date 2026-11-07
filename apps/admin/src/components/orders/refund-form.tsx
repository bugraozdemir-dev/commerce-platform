"use client";

import { useState } from "react";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { api, ApiError } from "@/lib/api";
import { refundReasonLabels } from "@/lib/labels";
import { formatMinor } from "@/lib/money";
import { invalidateOrder } from "@/lib/order-queries";
import type { AdminOrderDetail, Refund } from "@/lib/types";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";

// Sunucudaki kümülatif kuralın aynısı (yalnızca tahmin için): floor(kalemToplamı * toplamİadeAdedi / adet).
const cumulative = (lineTotal: number, quantity: number, units: number) =>
   Math.floor((lineTotal * units) / quantity);

export function RefundForm({
   order,
   refundedQty,
   shippingRefunded,
   onDone,
}: {
   order: AdminOrderDetail;
   refundedQty: Map<string, number>;
   shippingRefunded: boolean;
   onDone: () => void;
}) {
   const queryClient = useQueryClient();
   const [key, setKey] = useState(() => crypto.randomUUID());
   const [qty, setQty] = useState<Record<string, string>>({});
   const [includeShipping, setIncludeShipping] = useState(false);
   const [reason, setReason] = useState("CUSTOMER_REQUEST");
   const [note, setNote] = useState("");
   const [error, setError] = useState<string | null>(null);
   const [uncertain, setUncertain] = useState(false);

   const canRefundShipping = order.shipping.feeMinor > 0 && !shippingRefunded;
   const rows = order.items.map((item) => {
      const refunded = refundedQty.get(item.id) ?? 0;
      const remaining = item.quantity - refunded;
      const raw = (qty[item.id] ?? "").trim();
      const wanted = raw === "" ? 0 : Number(raw);
      const valid =
         raw === "" ||
         (Number.isInteger(wanted) && wanted >= 1 && wanted <= remaining);
      const estimate =
         valid && wanted > 0
            ? cumulative(
                 item.lineTotalMinor,
                 item.quantity,
                 refunded + wanted,
              ) - cumulative(item.lineTotalMinor, item.quantity, refunded)
            : 0;
      return { item, refunded, remaining, wanted, valid, estimate };
   });
   const lines = rows
      .filter((r) => r.valid && r.wanted > 0)
      .map((r) => ({ orderItemId: r.item.id, quantity: r.wanted }));
   const shipping = includeShipping && canRefundShipping;
   const allValid = rows.every((r) => r.valid);
   const total =
      rows.reduce((sum, r) => sum + r.estimate, 0) +
      (shipping ? order.shipping.feeMinor : 0);
   const nothing = lines.length === 0 && !shipping;

   const mutation = useMutation({
      mutationFn: () =>
         api<Refund>(`/orders/${order.orderNumber}/refunds`, {
            method: "POST",
            headers: { "Idempotency-Key": key },
            body: {
               lines,
               includeShipping: shipping,
               reason,
               note: note.trim() || null,
            },
         }),
      onSuccess: (refund) => {
         invalidateOrder(queryClient, order.orderNumber);
         if (refund.status === "INITIATED") {
            // Sağlayıcıdan yanıt alınamadı: aynı anahtarla devam edilir, form kilitlenir (farklı bir iade gönderilmesin).
            setUncertain(true);
            setError(null);
         } else if (refund.status === "FAILED") {
            setKey(crypto.randomUUID()); // reddedilen iade için yeniden deneme yeni anahtar ister
            setError(
               `Sağlayıcı iadeyi reddetti (${refund.failureCode ?? "bilinmeyen neden"}). İsterseniz yeniden deneyebilirsiniz.`,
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
         <div className="space-y-2">
            {rows.map(({ item, refunded, remaining, valid }) => (
               <div
                  key={item.id}
                  className="grid grid-cols-[1fr_auto] items-center gap-3 rounded-md border p-3"
               >
                  <div>
                     <div className="text-sm font-medium">
                        {item.productName}
                     </div>
                     <div className="text-xs text-muted-foreground">
                        {item.variantName} ·{" "}
                        <span className="font-mono">{item.sku}</span> · Toplam{" "}
                        {formatMinor(item.lineTotalMinor)} · İade edilen{" "}
                        {refunded}/{item.quantity}
                     </div>
                  </div>
                  <div className="w-28">
                     <Label htmlFor={`qty-${item.id}`} className="sr-only">
                        {item.productName} iade adedi
                     </Label>
                     <Input
                        id={`qty-${item.id}`}
                        inputMode="numeric"
                        placeholder={remaining > 0 ? `0-${remaining}` : "—"}
                        disabled={locked || remaining <= 0}
                        aria-invalid={!valid}
                        value={qty[item.id] ?? ""}
                        onChange={(e) =>
                           setQty((s) => ({ ...s, [item.id]: e.target.value }))
                        }
                     />
                     {!valid && (
                        <p className="mt-1 text-xs text-destructive">
                           1-{remaining} arası
                        </p>
                     )}
                  </div>
               </div>
            ))}
         </div>

         <div className="flex items-center gap-2">
            <input
               id="include-shipping"
               type="checkbox"
               className="size-4"
               checked={shipping}
               disabled={locked || !canRefundShipping}
               onChange={(e) => setIncludeShipping(e.target.checked)}
            />
            <Label htmlFor="include-shipping">
               Kargo ücretini de iade et ({formatMinor(order.shipping.feeMinor)}
               ){order.shipping.feeMinor === 0 && " — ücretsiz kargo"}
               {shippingRefunded && " — zaten iade edilmiş"}
            </Label>
         </div>

         <div className="grid gap-3 sm:grid-cols-2">
            <div className="space-y-2">
               <Label htmlFor="refund-reason">Neden</Label>
               <select
                  id="refund-reason"
                  className="h-9 w-full rounded-md border border-input bg-background px-3 text-sm"
                  value={reason}
                  disabled={locked}
                  onChange={(e) => setReason(e.target.value)}
               >
                  {Object.entries(refundReasonLabels).map(([value, text]) => (
                     <option key={value} value={value}>
                        {text}
                     </option>
                  ))}
               </select>
            </div>
            <div className="space-y-2">
               <Label htmlFor="refund-note">Not (isteğe bağlı)</Label>
               <Input
                  id="refund-note"
                  maxLength={500}
                  value={note}
                  disabled={locked}
                  onChange={(e) => setNote(e.target.value)}
               />
            </div>
         </div>

         <p className="rounded-md border p-3 text-sm">
            Tahmini iade tutarı: <strong>{formatMinor(total)}</strong>
            <span className="block text-xs text-muted-foreground">
               Kesin tutar sunucuda sipariş kaydındaki indirimli kalem
               tutarından hesaplanır. İade sağlayıcıya iletilir ve stoğa
               otomatik eklenmez.
            </span>
         </p>

         {uncertain && (
            <p
               role="status"
               className="rounded-md border border-amber-500/50 p-3 text-sm"
            >
               Ödeme sağlayıcısından yanıt alınamadı; iade kaydedildi ve sonucu
               uzlaştırmayla netleşecek. Aynı isteği tekrar göndermek güvenlidir
               (aynı iade döner, ikinci iade oluşmaz).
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
                  mutation.isPending || (!uncertain && (nothing || !allValid))
               }
               onClick={() => mutation.mutate()}
            >
               {mutation.isPending
                  ? "Gönderiliyor..."
                  : uncertain
                    ? "Aynı isteği tekrar dene"
                    : "İadeyi başlat"}
            </Button>
         </div>
      </div>
   );
}

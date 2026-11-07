"use client";

import { useState } from "react";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { api, ApiError } from "@/lib/api";
import { formatMinor } from "@/lib/money";
import { invalidateOrder } from "@/lib/order-queries";
import type { AdminOrderDetail, Refund } from "@/lib/types";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";

type CancelResponse = { orderStatus: string; refund: Refund | null };

export function CancelForm({
   order,
   refundedMinor,
   onDone,
}: {
   order: AdminOrderDetail;
   refundedMinor: number;
   onDone: () => void;
}) {
   const queryClient = useQueryClient();
   const [key] = useState(() => crypto.randomUUID());
   const [note, setNote] = useState("");
   const [error, setError] = useState<string | null>(null);
   const [outcome, setOutcome] = useState<"uncertain" | "refund-failed" | null>(
      null,
   );

   const mutation = useMutation({
      mutationFn: () =>
         api<CancelResponse>(`/orders/${order.orderNumber}/cancel-and-refund`, {
            method: "POST",
            headers: { "Idempotency-Key": key },
            body: { note: note.trim() || null },
         }),
      onSuccess: (res) => {
         invalidateOrder(queryClient, order.orderNumber);
         if (res.refund?.status === "INITIATED") setOutcome("uncertain");
         else if (res.refund?.status === "FAILED") setOutcome("refund-failed");
         else onDone();
      },
      onError: (e) =>
         setError(
            e instanceof ApiError
               ? e.message
               : "Bağlantı hatası. Lütfen tekrar deneyin.",
         ),
   });

   const finished = outcome === "refund-failed";

   return (
      <div className="space-y-4">
         <p className="text-sm">
            <strong>{order.orderNumber}</strong> siparişi iptal edilecek ve
            ödenen tutarın kalanı (
            <strong>
               {formatMinor(order.totals.totalMinor - refundedMinor)}
            </strong>{" "}
            civarı, kesin tutar sunucuda hesaplanır) müşteriye iade edilecek.
            Ayrılan stok serbest kalır, müşteriye e-posta gider.
         </p>
         <p className="rounded-md border p-3 text-sm text-muted-foreground">
            Bu işlem yalnızca ödemesi alınmış ve henüz kargolanmamış
            siparişlerde yapılır. İptal geri alınamaz.
         </p>
         <div className="space-y-2">
            <Label htmlFor="cancel-note">Not (isteğe bağlı)</Label>
            <Input
               id="cancel-note"
               maxLength={500}
               value={note}
               disabled={mutation.isPending || outcome !== null}
               onChange={(e) => setNote(e.target.value)}
            />
         </div>

         {outcome === "uncertain" && (
            <p
               role="status"
               className="rounded-md border border-amber-500/50 p-3 text-sm"
            >
               Sipariş iptal edildi. Ödeme sağlayıcısından iade yanıtı
               alınamadı; iade kaydedildi ve sonucu uzlaştırmayla netleşecek.
               Aynı isteği tekrar göndermek güvenlidir.
            </p>
         )}
         {finished && (
            <p
               role="alert"
               className="rounded-md border border-destructive/50 p-3 text-sm text-destructive"
            >
               Sipariş iptal edildi ama ödeme sağlayıcısı iadeyi reddetti.
               Siparişin sayfasından <strong>Kalem iadesi</strong> ile tüm
               kalemleri ve kargoyu seçerek iadeyi yeniden deneyebilirsiniz.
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
            {!finished && (
               <Button
                  type="button"
                  variant="destructive"
                  disabled={mutation.isPending}
                  onClick={() => mutation.mutate()}
               >
                  {mutation.isPending
                     ? "İşleniyor..."
                     : outcome === "uncertain"
                       ? "Aynı isteği tekrar dene"
                       : "Siparişi iptal et ve iade et"}
               </Button>
            )}
         </div>
      </div>
   );
}

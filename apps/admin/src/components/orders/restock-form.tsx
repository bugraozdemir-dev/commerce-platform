"use client";

import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api, ApiError } from "@/lib/api";
import { invalidateOrder } from "@/lib/order-queries";
import type { AdminOrderDetail, Refund, Warehouse } from "@/lib/types";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";

export function RestockForm({
   order,
   refund,
   onDone,
}: {
   order: AdminOrderDetail;
   refund: Refund;
   onDone: () => void;
}) {
   const queryClient = useQueryClient();
   const [warehouseId, setWarehouseId] = useState("");
   const [qty, setQty] = useState<Record<string, string>>({});
   const [error, setError] = useState<string | null>(null);

   const warehouses = useQuery({
      queryKey: ["warehouses"],
      queryFn: () => api<Warehouse[]>("/inventory/warehouses"),
   });
   const active = (warehouses.data ?? []).filter((w) => w.active);
   const selected = warehouseId || active[0]?.id || "";

   const rows = refund.items.map((i) => {
      const item = order.items.find((x) => x.id === i.orderItemId);
      const remaining = i.quantity - i.restockedQuantity;
      const raw = (qty[i.orderItemId] ?? "").trim();
      const wanted = raw === "" ? 0 : Number(raw);
      const valid =
         raw === "" ||
         (Number.isInteger(wanted) && wanted >= 1 && wanted <= remaining);
      return { i, item, remaining, wanted, valid };
   });
   const lines = rows
      .filter((r) => r.valid && r.wanted > 0)
      .map((r) => ({
         orderItemId: r.i.orderItemId,
         warehouseId: selected,
         quantity: r.wanted,
      }));

   const mutation = useMutation({
      mutationFn: () =>
         api<Refund>(`/refunds/${refund.id}/restock`, {
            method: "POST",
            body: { lines },
         }),
      onSuccess: () => {
         invalidateOrder(queryClient, order.orderNumber);
         queryClient.invalidateQueries({ queryKey: ["product"] }); // stok değişti
         onDone();
      },
      onError: (e) =>
         setError(
            e instanceof ApiError
               ? e.message
               : "Bağlantı hatası. Lütfen tekrar deneyin.",
         ),
   });

   return (
      <div className="space-y-4">
         <p className="text-sm text-muted-foreground">
            İade edilen ürün otomatik stoğa girmez. Ürünü kontrol edip
            satılabilir durumdaysa seçtiğiniz depoya ekleyin. İade edilen adedi
            aşamazsınız.
         </p>
         <div className="space-y-2">
            <Label htmlFor="restock-warehouse">Depo</Label>
            {warehouses.isError ? (
               <p role="alert" className="text-sm text-destructive">
                  Depolar yüklenemedi.
               </p>
            ) : active.length === 0 && !warehouses.isPending ? (
               <p className="text-sm text-muted-foreground">Aktif depo yok.</p>
            ) : (
               <select
                  id="restock-warehouse"
                  className="h-9 w-full rounded-md border border-input bg-background px-3 text-sm"
                  value={selected}
                  onChange={(e) => setWarehouseId(e.target.value)}
               >
                  {active.map((w) => (
                     <option key={w.id} value={w.id}>
                        {w.code} · {w.name}
                     </option>
                  ))}
               </select>
            )}
         </div>

         {rows.map(({ i, item, remaining, valid }) => (
            <div
               key={i.orderItemId}
               className="grid grid-cols-[1fr_auto] items-center gap-3 rounded-md border p-3"
            >
               <div>
                  <div className="text-sm font-medium">
                     {item?.productName ?? "Ürün"}
                  </div>
                  <div className="text-xs text-muted-foreground">
                     {item?.variantName} · İade edilen {i.quantity} · Stoğa
                     alınan {i.restockedQuantity}
                  </div>
               </div>
               <div className="w-28">
                  <Label
                     htmlFor={`restock-${i.orderItemId}`}
                     className="sr-only"
                  >
                     Stoğa alınacak adet
                  </Label>
                  <Input
                     id={`restock-${i.orderItemId}`}
                     inputMode="numeric"
                     placeholder={remaining > 0 ? `0-${remaining}` : "—"}
                     disabled={remaining <= 0 || mutation.isPending}
                     aria-invalid={!valid}
                     value={qty[i.orderItemId] ?? ""}
                     onChange={(e) =>
                        setQty((s) => ({
                           ...s,
                           [i.orderItemId]: e.target.value,
                        }))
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

         {error && (
            <p role="alert" className="text-sm text-destructive">
               {error}
            </p>
         )}
         <div className="flex justify-end gap-2">
            <Button type="button" variant="outline" onClick={onDone}>
               Vazgeç
            </Button>
            <Button
               type="button"
               disabled={
                  mutation.isPending ||
                  lines.length === 0 ||
                  !selected ||
                  rows.some((r) => !r.valid)
               }
               onClick={() => mutation.mutate()}
            >
               {mutation.isPending ? "Ekleniyor..." : "Stoğa al"}
            </Button>
         </div>
      </div>
   );
}

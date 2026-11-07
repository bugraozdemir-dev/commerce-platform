"use client";

import { useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { formatMinor } from "@/lib/money";
import type { ShippingMethod } from "@/lib/types";
import { QueryError } from "@/components/query-error";
import { ShippingForm } from "@/components/shipping/shipping-form";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import {
   Dialog,
   DialogContent,
   DialogDescription,
   DialogHeader,
   DialogTitle,
} from "@/components/ui/dialog";
import {
   Table,
   TableBody,
   TableCell,
   TableHead,
   TableHeader,
   TableRow,
} from "@/components/ui/table";

export function ShippingManager() {
   const [editing, setEditing] = useState<ShippingMethod | "new" | null>(null);
   const { data, isPending, error } = useQuery({
      queryKey: ["shipping-methods"],
      queryFn: () => api<ShippingMethod[]>("/shipping-methods"),
   });

   if (isPending) return <p className="text-muted-foreground">Yükleniyor...</p>;
   if (error) return <QueryError error={error} what="Kargo yöntemleri" />;

   const noActive = !data.some((m) => m.active);

   return (
      <div className="space-y-4">
         {noActive && (
            <p
               role="alert"
               className="rounded-md border border-destructive/50 p-3 text-sm text-destructive"
            >
               Aktif kargo yöntemi yok: müşteriler şu anda sipariş veremez. En
               az bir yöntem oluşturup aktif yapın.
            </p>
         )}
         <p className="text-sm text-muted-foreground">
            Müşteri ödeme sırasında bir yöntem seçer. Varsayılan işaretli yöntem
            önceden seçili gelir; yoksa müşterinin ödeyeceği ücreti en düşük
            olan yöntem seçilir. Ücret değişikliği geçmiş siparişleri etkilemez.
         </p>
         <div className="flex justify-end">
            <Button onClick={() => setEditing("new")}>Yeni yöntem</Button>
         </div>

         {data.length === 0 ? (
            <div className="rounded-lg border border-dashed p-8 text-center text-muted-foreground">
               Henüz kargo yöntemi yok.
            </div>
         ) : (
            <Table>
               <TableHeader>
                  <TableRow>
                     <TableHead>Sıra</TableHead>
                     <TableHead>Yöntem</TableHead>
                     <TableHead>Firma</TableHead>
                     <TableHead className="text-right">Ücret</TableHead>
                     <TableHead className="text-right">
                        Ücretsiz eşiği
                     </TableHead>
                     <TableHead>Teslim</TableHead>
                     <TableHead>Durum</TableHead>
                     <TableHead className="text-right">İşlem</TableHead>
                  </TableRow>
               </TableHeader>
               <TableBody>
                  {data.map((m) => (
                     <TableRow key={m.id}>
                        <TableCell>{m.sortOrder}</TableCell>
                        <TableCell>
                           <div className="font-medium">{m.name}</div>
                           <div className="font-mono text-xs text-muted-foreground">
                              {m.code}
                           </div>
                        </TableCell>
                        <TableCell className="font-mono text-xs">
                           {m.carrierCode}
                        </TableCell>
                        <TableCell className="text-right">
                           {formatMinor(m.baseFeeMinor)}
                        </TableCell>
                        <TableCell className="text-right">
                           {m.freeThresholdMinor != null
                              ? formatMinor(m.freeThresholdMinor)
                              : "—"}
                        </TableCell>
                        <TableCell>
                           {m.estimatedDaysMin === m.estimatedDaysMax
                              ? `${m.estimatedDaysMin} gün`
                              : `${m.estimatedDaysMin}-${m.estimatedDaysMax} gün`}
                        </TableCell>
                        <TableCell className="space-x-1">
                           <Badge variant={m.active ? "default" : "secondary"}>
                              {m.active ? "Aktif" : "Pasif"}
                           </Badge>
                           {m.defaultMethod && (
                              <Badge variant="outline">Varsayılan</Badge>
                           )}
                        </TableCell>
                        <TableCell className="text-right">
                           <Button
                              variant="outline"
                              size="sm"
                              onClick={() => setEditing(m)}
                           >
                              Düzenle
                           </Button>
                        </TableCell>
                     </TableRow>
                  ))}
               </TableBody>
            </Table>
         )}

         <Dialog
            open={editing !== null}
            onOpenChange={(open) => !open && setEditing(null)}
         >
            <DialogContent className="max-h-[90vh] overflow-y-auto sm:max-w-2xl">
               <DialogHeader>
                  <DialogTitle>
                     {editing === "new"
                        ? "Yeni kargo yöntemi"
                        : "Kargo yöntemini düzenle"}
                  </DialogTitle>
                  <DialogDescription>
                     Tutarlar KDV dahildir. Kargo KDV oranını mali müşavirinizle
                     doğrulayın.
                  </DialogDescription>
               </DialogHeader>
               {editing !== null && (
                  <ShippingForm
                     key={editing === "new" ? "new" : editing.id}
                     method={editing === "new" ? undefined : editing}
                     onDone={() => setEditing(null)}
                  />
               )}
            </DialogContent>
         </Dialog>
      </div>
   );
}

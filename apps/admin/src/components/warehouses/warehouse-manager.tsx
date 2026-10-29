"use client";

import { useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { api, ApiError } from "@/lib/api";
import type { Warehouse } from "@/lib/types";
import { WarehouseForm } from "@/components/warehouses/warehouse-form";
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

export function WarehouseManager() {
   // null = pencere kapalı, "new" = yeni depo, Warehouse = düzenleme
   const [editing, setEditing] = useState<Warehouse | "new" | null>(null);

   const { data, isPending, error } = useQuery({
      queryKey: ["warehouses"],
      queryFn: () => api<Warehouse[]>("/inventory/warehouses"),
   });

   if (isPending) return <p className="text-muted-foreground">Yükleniyor...</p>;

   if (error) {
      const forbidden = error instanceof ApiError && error.status === 403;
      return (
         <p role="alert" className="text-destructive">
            {forbidden
               ? "Bu sayfa için yetkiniz yok."
               : "Depolar yüklenemedi. Lütfen sayfayı yenileyin."}
         </p>
      );
   }

   return (
      <div className="space-y-4">
         <div className="flex justify-end">
            <Button onClick={() => setEditing("new")}>Yeni depo</Button>
         </div>

         {data.length === 0 ? (
            <div className="rounded-lg border border-dashed p-8 text-center text-muted-foreground">
               Henüz depo yok. Stok girebilmek için önce bir depo oluşturun.
            </div>
         ) : (
            <Table>
               <TableHeader>
                  <TableRow>
                     <TableHead>Kod</TableHead>
                     <TableHead>Ad</TableHead>
                     <TableHead>Şehir</TableHead>
                     <TableHead>Durum</TableHead>
                     <TableHead className="text-right">İşlem</TableHead>
                  </TableRow>
               </TableHeader>
               <TableBody>
                  {data.map((w) => (
                     <TableRow key={w.id}>
                        <TableCell className="font-mono">{w.code}</TableCell>
                        <TableCell>{w.name}</TableCell>
                        <TableCell>{w.city ?? "—"}</TableCell>
                        <TableCell>
                           <Badge variant={w.active ? "default" : "secondary"}>
                              {w.active ? "Aktif" : "Pasif"}
                           </Badge>
                        </TableCell>
                        <TableCell className="text-right">
                           <Button
                              variant="outline"
                              size="sm"
                              onClick={() => setEditing(w)}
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
            <DialogContent>
               <DialogHeader>
                  <DialogTitle>
                     {editing === "new" ? "Yeni depo" : "Depoyu düzenle"}
                  </DialogTitle>
                  <DialogDescription>
                     Depo bilgilerini girin. Kod benzersiz olmalıdır.
                  </DialogDescription>
               </DialogHeader>
               {editing !== null && (
                  // key: farklı depo/yeni depo arasında form durumu sıfırlansın.
                  <WarehouseForm
                     key={editing === "new" ? "new" : editing.id}
                     warehouse={editing === "new" ? undefined : editing}
                     onDone={() => setEditing(null)}
                  />
               )}
            </DialogContent>
         </Dialog>
      </div>
   );
}

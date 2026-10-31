"use client";

import { useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { api } from "@/lib/api";
import type { Brand } from "@/lib/types";
import { BrandForm } from "@/components/brands/brand-form";
import { BrandMerge } from "@/components/brands/brand-merge";
import { QueryError } from "@/components/query-error";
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

type DialogState =
   | { kind: "new" }
   | { kind: "edit"; brand: Brand }
   | { kind: "merge"; brand: Brand }
   | null;

export function BrandManager() {
   const [dialog, setDialog] = useState<DialogState>(null);
   const close = () => setDialog(null);

   const { data, isPending, error } = useQuery({
      queryKey: ["brands"],
      queryFn: () => api<Brand[]>("/catalog/brands"),
   });

   if (isPending) return <p className="text-muted-foreground">Yükleniyor...</p>;
   if (error) return <QueryError error={error} what="Markalar" />;

   const title =
      dialog?.kind === "new"
         ? "Yeni marka"
         : dialog?.kind === "edit"
           ? "Markayı düzenle"
           : "Markayı birleştir";
   const description =
      dialog?.kind === "merge"
         ? "Aynı markanın kopya kayıtlarını tek kayıtta toplayın."
         : "Aynı markanın farklı yazımları (Mavi, MAVİ) tek kayıt sayılır.";

   return (
      <div className="space-y-4">
         <div className="flex justify-end">
            <Button onClick={() => setDialog({ kind: "new" })}>
               Yeni marka
            </Button>
         </div>

         {data.length === 0 ? (
            <div className="rounded-lg border border-dashed p-8 text-center text-muted-foreground">
               Henüz marka yok.
            </div>
         ) : (
            <Table>
               <TableHeader>
                  <TableRow>
                     <TableHead>Ad</TableHead>
                     <TableHead>Slug</TableHead>
                     <TableHead className="text-right">Ürün</TableHead>
                     <TableHead>Durum</TableHead>
                     <TableHead className="text-right">İşlem</TableHead>
                  </TableRow>
               </TableHeader>
               <TableBody>
                  {data.map((b) => (
                     <TableRow key={b.id}>
                        <TableCell className="font-medium">{b.name}</TableCell>
                        <TableCell className="font-mono text-xs">
                           {b.slug}
                        </TableCell>
                        <TableCell className="text-right">
                           {b.productCount}
                        </TableCell>
                        <TableCell>
                           <Badge variant={b.active ? "default" : "secondary"}>
                              {b.active ? "Aktif" : "Pasif"}
                           </Badge>
                        </TableCell>
                        <TableCell className="space-x-2 text-right">
                           <Button
                              variant="outline"
                              size="sm"
                              onClick={() =>
                                 setDialog({ kind: "edit", brand: b })
                              }
                           >
                              Düzenle
                           </Button>
                           <Button
                              variant="outline"
                              size="sm"
                              disabled={data.length < 2}
                              onClick={() =>
                                 setDialog({ kind: "merge", brand: b })
                              }
                           >
                              Birleştir
                           </Button>
                        </TableCell>
                     </TableRow>
                  ))}
               </TableBody>
            </Table>
         )}

         <Dialog
            open={dialog !== null}
            onOpenChange={(open) => !open && close()}
         >
            <DialogContent>
               <DialogHeader>
                  <DialogTitle>{title}</DialogTitle>
                  <DialogDescription>{description}</DialogDescription>
               </DialogHeader>
               {dialog?.kind === "new" && (
                  <BrandForm key="new" onDone={close} />
               )}
               {dialog?.kind === "edit" && (
                  <BrandForm
                     key={dialog.brand.id}
                     brand={dialog.brand}
                     onDone={close}
                  />
               )}
               {dialog?.kind === "merge" && (
                  <BrandMerge
                     key={dialog.brand.id}
                     source={dialog.brand}
                     targets={data.filter(
                        (b) => b.id !== dialog.brand.id && b.active,
                     )}
                     onDone={close}
                  />
               )}
            </DialogContent>
         </Dialog>
      </div>
   );
}

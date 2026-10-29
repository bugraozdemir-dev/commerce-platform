"use client";

import { useState } from "react";
import { formatMinor } from "@/lib/money";
import type { ProductDetail, Variant } from "@/lib/types";
import { StockPanel } from "@/components/products/stock-panel";
import { VariantForm } from "@/components/products/variant-form";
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
   | { kind: "add" }
   | { kind: "edit"; variant: Variant }
   | { kind: "stock"; variant: Variant }
   | null;

export function VariantsSection({ product }: { product: ProductDetail }) {
   const [dialog, setDialog] = useState<DialogState>(null);
   const close = () => setDialog(null);

   const title =
      dialog?.kind === "add"
         ? "Yeni varyant"
         : dialog?.kind === "edit"
           ? "Varyantı düzenle"
           : dialog?.kind === "stock"
             ? `Stok: ${dialog.variant.sku}`
             : "";

   return (
      <section className="space-y-4">
         <div className="flex items-center justify-between">
            <h2 className="text-lg font-semibold">Varyantlar</h2>
            <Button
               variant="outline"
               size="sm"
               onClick={() => setDialog({ kind: "add" })}
            >
               Varyant ekle
            </Button>
         </div>

         <Table>
            <TableHeader>
               <TableRow>
                  <TableHead>SKU</TableHead>
                  <TableHead>Ad</TableHead>
                  <TableHead>Fiyat (KDV dahil)</TableHead>
                  <TableHead>KDV</TableHead>
                  <TableHead>Durum</TableHead>
                  <TableHead className="text-right">İşlem</TableHead>
               </TableRow>
            </TableHeader>
            <TableBody>
               {product.variants.map((v) => (
                  <TableRow key={v.id}>
                     <TableCell className="font-mono text-xs">
                        {v.sku}
                     </TableCell>
                     <TableCell>{v.name}</TableCell>
                     <TableCell>
                        {formatMinor(v.priceMinor)}
                        {v.compareAtPriceMinor !== null && (
                           <span className="ml-2 text-xs text-muted-foreground line-through">
                              {formatMinor(v.compareAtPriceMinor)}
                           </span>
                        )}
                     </TableCell>
                     <TableCell>%{v.taxRatePercent}</TableCell>
                     <TableCell>
                        <Badge
                           variant={
                              v.status === "ACTIVE" ? "default" : "secondary"
                           }
                        >
                           {v.status === "ACTIVE" ? "Aktif" : "Pasif"}
                        </Badge>
                     </TableCell>
                     <TableCell className="space-x-2 text-right">
                        <Button
                           variant="outline"
                           size="sm"
                           onClick={() =>
                              setDialog({ kind: "stock", variant: v })
                           }
                        >
                           Stok
                        </Button>
                        <Button
                           variant="outline"
                           size="sm"
                           onClick={() =>
                              setDialog({ kind: "edit", variant: v })
                           }
                        >
                           Düzenle
                        </Button>
                     </TableCell>
                  </TableRow>
               ))}
            </TableBody>
         </Table>

         <Dialog
            open={dialog !== null}
            onOpenChange={(open) => !open && close()}
         >
            <DialogContent
               className={`max-h-[90vh] overflow-y-auto ${dialog?.kind === "stock" ? "sm:max-w-2xl" : ""}`}
            >
               <DialogHeader>
                  <DialogTitle>{title}</DialogTitle>
                  <DialogDescription>
                     {dialog?.kind === "stock"
                        ? "Depo bazlı stok durumu ve stok düzeltme."
                        : "Fiyatlar KDV dahil, TL cinsindendir."}
                  </DialogDescription>
               </DialogHeader>
               {dialog?.kind === "add" && (
                  <VariantForm
                     key="add"
                     productId={product.id}
                     onDone={close}
                  />
               )}
               {dialog?.kind === "edit" && (
                  <VariantForm
                     key={dialog.variant.id}
                     productId={product.id}
                     variant={dialog.variant}
                     onDone={close}
                  />
               )}
               {dialog?.kind === "stock" && (
                  <StockPanel
                     key={dialog.variant.id}
                     variant={dialog.variant}
                  />
               )}
            </DialogContent>
         </Dialog>
      </section>
   );
}

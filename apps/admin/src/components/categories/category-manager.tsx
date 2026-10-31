"use client";

import { useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { flattenTree } from "@/lib/category-tree";
import type { Category } from "@/lib/types";
import { CategoryForm } from "@/components/categories/category-form";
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

export function CategoryManager() {
   // null = kapalı, "new" = yeni kategori, Category = düzenleme
   const [editing, setEditing] = useState<Category | "new" | null>(null);

   const { data, isPending, error } = useQuery({
      queryKey: ["categories"],
      queryFn: () => api<Category[]>("/catalog/categories"),
   });

   if (isPending) return <p className="text-muted-foreground">Yükleniyor...</p>;
   if (error) return <QueryError error={error} what="Kategoriler" />;

   const rows = flattenTree(data);

   return (
      <div className="space-y-4">
         <div className="flex justify-end">
            <Button onClick={() => setEditing("new")}>Yeni kategori</Button>
         </div>

         {rows.length === 0 ? (
            <div className="rounded-lg border border-dashed p-8 text-center text-muted-foreground">
               Henüz kategori yok.
            </div>
         ) : (
            <Table>
               <TableHeader>
                  <TableRow>
                     <TableHead>Ad</TableHead>
                     <TableHead>Slug</TableHead>
                     <TableHead className="text-right">Sıra</TableHead>
                     <TableHead>Durum</TableHead>
                     <TableHead className="text-right">İşlem</TableHead>
                  </TableRow>
               </TableHeader>
               <TableBody>
                  {rows.map((c) => (
                     <TableRow key={c.id}>
                        <TableCell
                           className="font-medium"
                           style={{ paddingLeft: `${0.5 + c.depth * 1.5}rem` }}
                        >
                           {c.depth > 0 && (
                              <span
                                 aria-hidden="true"
                                 className="mr-1 text-muted-foreground"
                              >
                                 └
                              </span>
                           )}
                           {c.name}
                        </TableCell>
                        <TableCell className="font-mono text-xs">
                           {c.slug}
                        </TableCell>
                        <TableCell className="text-right">
                           {c.sortOrder}
                        </TableCell>
                        <TableCell>
                           <Badge variant={c.active ? "default" : "secondary"}>
                              {c.active ? "Aktif" : "Pasif"}
                           </Badge>
                        </TableCell>
                        <TableCell className="text-right">
                           <Button
                              variant="outline"
                              size="sm"
                              onClick={() => setEditing(c)}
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
                     {editing === "new"
                        ? "Yeni kategori"
                        : "Kategoriyi düzenle"}
                  </DialogTitle>
                  <DialogDescription>
                     Kategoriler ürünleri gruplar; üst kategori seçerek ağaç
                     oluşturabilirsiniz.
                  </DialogDescription>
               </DialogHeader>
               {editing !== null && (
                  <CategoryForm
                     key={editing === "new" ? "new" : editing.id}
                     category={editing === "new" ? undefined : editing}
                     all={data}
                     onDone={() => setEditing(null)}
                  />
               )}
            </DialogContent>
         </Dialog>
      </div>
   );
}

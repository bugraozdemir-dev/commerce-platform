"use client";

import { useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { api } from "@/lib/api";
import type { CustomerGroup } from "@/lib/types";
import { GroupForm } from "@/components/groups/group-form";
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

export function GroupManager() {
   // null = kapalı, "new" = yeni grup, CustomerGroup = düzenleme
   const [editing, setEditing] = useState<CustomerGroup | "new" | null>(null);

   const { data, isPending, error } = useQuery({
      queryKey: ["customer-groups"],
      queryFn: () => api<CustomerGroup[]>("/customer-groups"),
   });

   if (isPending) return <p className="text-muted-foreground">Yükleniyor...</p>;
   if (error) return <QueryError error={error} what="Gruplar" />;

   return (
      <div className="space-y-4">
         <div className="flex justify-end">
            <Button onClick={() => setEditing("new")}>Yeni grup</Button>
         </div>

         {data.length === 0 ? (
            <div className="rounded-lg border border-dashed p-8 text-center text-muted-foreground">
               Henüz grup yok.
            </div>
         ) : (
            <Table>
               <TableHeader>
                  <TableRow>
                     <TableHead>Kod</TableHead>
                     <TableHead>Ad</TableHead>
                     <TableHead className="text-right">Süre (gün)</TableHead>
                     <TableHead>Durum</TableHead>
                     <TableHead className="text-right">İşlem</TableHead>
                  </TableRow>
               </TableHeader>
               <TableBody>
                  {data.map((g) => (
                     <TableRow key={g.id}>
                        <TableCell className="font-mono">{g.code}</TableCell>
                        <TableCell>
                           <div className="font-medium">{g.name}</div>
                           {g.description && (
                              <div className="text-xs text-muted-foreground">
                                 {g.description}
                              </div>
                           )}
                        </TableCell>
                        <TableCell className="text-right">
                           {g.validityDays}
                        </TableCell>
                        <TableCell>
                           <Badge variant={g.active ? "default" : "secondary"}>
                              {g.active ? "Aktif" : "Pasif"}
                           </Badge>
                        </TableCell>
                        <TableCell className="text-right">
                           <Button
                              variant="outline"
                              size="sm"
                              onClick={() => setEditing(g)}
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
                     {editing === "new" ? "Yeni grup" : "Grubu düzenle"}
                  </DialogTitle>
                  <DialogDescription>
                     Müşteri grupları, onaylı üyelere özel avantajlar için
                     kullanılır.
                  </DialogDescription>
               </DialogHeader>
               {editing !== null && (
                  <GroupForm
                     key={editing === "new" ? "new" : editing.id}
                     group={editing === "new" ? undefined : editing}
                     onDone={() => setEditing(null)}
                  />
               )}
            </DialogContent>
         </Dialog>
      </div>
   );
}

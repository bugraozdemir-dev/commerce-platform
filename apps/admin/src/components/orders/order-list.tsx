"use client";

import { useState } from "react";
import Link from "next/link";
import { keepPreviousData, useQuery } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { formatDateTime } from "@/lib/format";
import { orderStatusLabels, orderStatusVariant } from "@/lib/labels";
import { formatMinor } from "@/lib/money";
import type { AdminOrderSummary, PageResponse } from "@/lib/types";
import { QueryError } from "@/components/query-error";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import {
   Table,
   TableBody,
   TableCell,
   TableHead,
   TableHeader,
   TableRow,
} from "@/components/ui/table";

const PAGE_SIZE = 20;

export function OrderList() {
   const [searchInput, setSearchInput] = useState("");
   const [q, setQ] = useState("");
   const [status, setStatus] = useState("");
   const [page, setPage] = useState(0);

   const { data, isPending, isFetching, error } = useQuery({
      queryKey: ["orders", { q, status, page }],
      queryFn: () => {
         const params = new URLSearchParams({
            page: String(page),
            size: String(PAGE_SIZE),
         });
         if (q) params.set("q", q);
         if (status) params.set("status", status);
         return api<PageResponse<AdminOrderSummary>>(`/orders?${params}`);
      },
      placeholderData: keepPreviousData,
   });

   if (error) return <QueryError error={error} what="Siparişler" />;

   return (
      <div className="space-y-4">
         <div className="flex flex-wrap items-center gap-2">
            <form
               className="flex gap-2"
               onSubmit={(e) => {
                  e.preventDefault();
                  setPage(0);
                  setQ(searchInput.trim());
               }}
            >
               <Input
                  aria-label="Sipariş numarası ya da e-posta ara"
                  placeholder="Sipariş no / e-posta"
                  className="w-64"
                  value={searchInput}
                  onChange={(e) => setSearchInput(e.target.value)}
               />
               <Button type="submit" variant="outline">
                  Ara
               </Button>
            </form>
            <select
               aria-label="Duruma göre süz"
               className="h-9 rounded-md border border-input bg-background px-3 text-sm"
               value={status}
               onChange={(e) => {
                  setPage(0);
                  setStatus(e.target.value);
               }}
            >
               <option value="">Tüm durumlar</option>
               {Object.entries(orderStatusLabels).map(([value, text]) => (
                  <option key={value} value={value}>
                     {text}
                  </option>
               ))}
            </select>
         </div>

         {isPending ? (
            <p className="text-muted-foreground">Yükleniyor...</p>
         ) : data.items.length === 0 ? (
            <div className="rounded-lg border border-dashed p-8 text-center text-muted-foreground">
               {q || status
                  ? "Aramanızla eşleşen sipariş yok."
                  : "Henüz sipariş yok."}
            </div>
         ) : (
            <div aria-busy={isFetching}>
               <Table>
                  <TableHeader>
                     <TableRow>
                        <TableHead>Sipariş</TableHead>
                        <TableHead>Tarih</TableHead>
                        <TableHead>Müşteri</TableHead>
                        <TableHead className="text-right">Adet</TableHead>
                        <TableHead className="text-right">Toplam</TableHead>
                        <TableHead>Durum</TableHead>
                     </TableRow>
                  </TableHeader>
                  <TableBody>
                     {data.items.map((o) => (
                        <TableRow key={o.orderNumber}>
                           <TableCell className="font-mono">
                              <Link
                                 href={`/orders/${o.orderNumber}`}
                                 className="hover:underline"
                              >
                                 {o.orderNumber}
                              </Link>
                           </TableCell>
                           <TableCell>{formatDateTime(o.createdAt)}</TableCell>
                           <TableCell>
                              <div>{o.contactEmail}</div>
                              <div className="text-xs text-muted-foreground">
                                 {o.registered ? "Üye" : "Misafir"}
                              </div>
                           </TableCell>
                           <TableCell className="text-right">
                              {o.itemCount}
                           </TableCell>
                           <TableCell className="text-right">
                              {formatMinor(o.totalMinor)}
                           </TableCell>
                           <TableCell>
                              <Badge variant={orderStatusVariant(o.status)}>
                                 {orderStatusLabels[o.status] ?? o.status}
                              </Badge>
                           </TableCell>
                        </TableRow>
                     ))}
                  </TableBody>
               </Table>
               <div className="mt-4 flex items-center justify-between text-sm">
                  <span className="text-muted-foreground">
                     Sayfa {data.page + 1} / {Math.max(data.totalPages, 1)} ·{" "}
                     {data.totalElements} sipariş
                  </span>
                  <div className="flex gap-2">
                     <Button
                        variant="outline"
                        size="sm"
                        disabled={page === 0}
                        onClick={() => setPage((p) => p - 1)}
                     >
                        Önceki
                     </Button>
                     <Button
                        variant="outline"
                        size="sm"
                        disabled={page + 1 >= data.totalPages}
                        onClick={() => setPage((p) => p + 1)}
                     >
                        Sonraki
                     </Button>
                  </div>
               </div>
            </div>
         )}
      </div>
   );
}

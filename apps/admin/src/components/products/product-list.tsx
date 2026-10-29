"use client";

import { useState } from "react";
import { keepPreviousData, useQuery } from "@tanstack/react-query";
import { api } from "@/lib/api";
import type { PageResponse, ProductStatus, ProductSummary } from "@/lib/types";
import { QueryError } from "@/components/query-error";
import { Badge } from "@/components/ui/badge";
import { Button, buttonVariants } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import {
   Table,
   TableBody,
   TableCell,
   TableHead,
   TableHeader,
   TableRow,
} from "@/components/ui/table";
import Link from "next/link";

const PAGE_SIZE = 20;

const statusLabels: Record<ProductStatus, string> = {
   DRAFT: "Taslak",
   ACTIVE: "Aktif",
   ARCHIVED: "Arşiv",
};
const statusVariants: Record<
   ProductStatus,
   "default" | "secondary" | "outline"
> = {
   DRAFT: "secondary",
   ACTIVE: "default",
   ARCHIVED: "outline",
};

export function ProductList() {
   const [searchInput, setSearchInput] = useState(""); // kutuya yazılan
   const [q, setQ] = useState(""); // "Ara"ya basınca uygulanan
   const [status, setStatus] = useState<ProductStatus | "">("");
   const [page, setPage] = useState(0);

   const { data, isPending, isFetching, error } = useQuery({
      // Süzgeç ya da sayfa değişince anahtar değişir; TanStack yeni veriyi çeker.
      queryKey: ["products", { q, status, page }],
      queryFn: () => {
         const params = new URLSearchParams({
            page: String(page),
            size: String(PAGE_SIZE),
         });
         if (q) params.set("q", q);
         if (status) params.set("status", status);
         return api<PageResponse<ProductSummary>>(
            `/catalog/products?${params}`,
         );
      },
      // Yeni sayfa gelene kadar eski sayfa görünsün; tablo yanıp sönmesin.
      placeholderData: keepPreviousData,
   });

   if (error) return <QueryError error={error} what="Ürünler" />;

   const filtered = q !== "" || status !== "";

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
                  aria-label="Ürün adında ara"
                  placeholder="Ürün adı ara"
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
                  setStatus(e.target.value as ProductStatus | "");
               }}
            >
               <option value="">Tüm durumlar</option>
               <option value="DRAFT">Taslak</option>
               <option value="ACTIVE">Aktif</option>
               <option value="ARCHIVED">Arşiv</option>
            </select>
            <Link
               href="/products/new"
               className={`${buttonVariants()} ml-auto`}
            >
               Yeni ürün
            </Link>
         </div>

         {isPending ? (
            <p className="text-muted-foreground">Yükleniyor...</p>
         ) : data.items.length === 0 ? (
            <div className="rounded-lg border border-dashed p-8 text-center text-muted-foreground">
               {filtered ? "Aramanızla eşleşen ürün yok." : "Henüz ürün yok."}
            </div>
         ) : (
            <div aria-busy={isFetching}>
               <Table>
                  <TableHeader>
                     <TableRow>
                        <TableHead>Ad</TableHead>
                        <TableHead>Slug</TableHead>
                        <TableHead>Marka</TableHead>
                        <TableHead>Durum</TableHead>
                        <TableHead>Oluşturulma</TableHead>
                     </TableRow>
                  </TableHeader>
                  <TableBody>
                     {data.items.map((p) => (
                        <TableRow key={p.id}>
                           <TableCell className="font-medium">
                              <Link
                                 href={`/products/${p.id}`}
                                 className="hover:underline"
                              >
                                 {p.name}
                              </Link>
                           </TableCell>
                           <TableCell className="font-mono text-xs">
                              {p.slug}
                           </TableCell>
                           <TableCell>{p.brand ?? "—"}</TableCell>
                           <TableCell>
                              <Badge variant={statusVariants[p.status]}>
                                 {statusLabels[p.status]}
                              </Badge>
                           </TableCell>
                           <TableCell>
                              {new Date(p.createdAt).toLocaleDateString(
                                 "tr-TR",
                              )}
                           </TableCell>
                        </TableRow>
                     ))}
                  </TableBody>
               </Table>

               <div className="mt-4 flex items-center justify-between text-sm">
                  <span className="text-muted-foreground">
                     Sayfa {data.page + 1} / {Math.max(data.totalPages, 1)} ·{" "}
                     {data.totalElements} ürün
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

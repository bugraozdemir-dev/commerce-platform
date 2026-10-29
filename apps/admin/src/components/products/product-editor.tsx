"use client";

import Link from "next/link";
import { useQuery } from "@tanstack/react-query";
import { api, ApiError } from "@/lib/api";
import type { ProductDetail } from "@/lib/types";
import { QueryError } from "@/components/query-error";
import { ProductInfoForm } from "@/components/products/product-info-form";
import { VariantsSection } from "@/components/products/variants-section";

export function ProductEditor({ id }: { id: string }) {
   const { data, isPending, error } = useQuery({
      queryKey: ["product", id],
      queryFn: () => api<ProductDetail>(`/catalog/products/${id}`),
   });

   if (isPending) return <p className="text-muted-foreground">Yükleniyor...</p>;
   if (error) {
      if (error instanceof ApiError && error.status === 404) {
         return (
            <p>
               Ürün bulunamadı.{" "}
               <Link href="/products" className="underline">
                  Listeye dön
               </Link>
            </p>
         );
      }
      return <QueryError error={error} what="Ürün" />;
   }

   return (
      <div className="space-y-8">
         <ProductInfoForm product={data} />
         <VariantsSection product={data} />
      </div>
   );
}

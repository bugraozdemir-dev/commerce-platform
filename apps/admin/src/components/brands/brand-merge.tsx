"use client";

import { useState } from "react";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { api, ApiError } from "@/lib/api";
import type { Brand } from "@/lib/types";
import { Button } from "@/components/ui/button";
import { Label } from "@/components/ui/label";

export function BrandMerge({
   source,
   targets,
   onDone,
}: {
   source: Brand;
   targets: Brand[];
   onDone: () => void;
}) {
   const queryClient = useQueryClient();
   const [targetId, setTargetId] = useState("");
   const [error, setError] = useState<string | null>(null);
   const target = targets.find((t) => t.id === targetId);

   const mutation = useMutation({
      mutationFn: () =>
         api<Brand>(`/catalog/brands/${source.id}/merge`, {
            method: "POST",
            body: { targetId },
         }),
      onSuccess: () => {
         queryClient.invalidateQueries({ queryKey: ["brands"] });
         queryClient.invalidateQueries({ queryKey: ["products"] });
         queryClient.invalidateQueries({ queryKey: ["product"] });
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
         <div className="space-y-2">
            <Label htmlFor="merge-target">Hedef marka</Label>
            <select
               id="merge-target"
               className="h-9 w-full rounded-md border border-input bg-background px-3 text-sm"
               value={targetId}
               onChange={(e) => {
                  setTargetId(e.target.value);
                  setError(null);
               }}
            >
               <option value="">Marka seçin</option>
               {targets.map((t) => (
                  <option key={t.id} value={t.id}>
                     {t.name}
                  </option>
               ))}
            </select>
         </div>

         {target && (
            <p className="rounded-md border border-destructive/40 p-3 text-sm">
               <strong>{source.name}</strong> markasındaki{" "}
               <strong>{source.productCount}</strong> ürün{" "}
               <strong>{target.name}</strong> markasına taşınacak ve{" "}
               <strong>{source.name}</strong> silinecek. Bu işlem geri alınamaz.
            </p>
         )}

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
               variant="destructive"
               disabled={!targetId || mutation.isPending}
               onClick={() => {
                  setError(null);
                  mutation.mutate();
               }}
            >
               {mutation.isPending ? "Birleştiriliyor..." : "Birleştir"}
            </Button>
         </div>
      </div>
   );
}

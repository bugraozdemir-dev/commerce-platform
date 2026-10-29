"use client";

import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api, ApiError } from "@/lib/api";
import type { Brand } from "@/lib/types";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";

export function BrandSelect({
   id,
   value,
   onChange,
}: {
   id: string;
   value: string;
   onChange: (brandId: string) => void;
}) {
   const queryClient = useQueryClient();
   const [adding, setAdding] = useState(false);
   const [newName, setNewName] = useState("");
   const [error, setError] = useState<string | null>(null);

   const {
      data: brands = [],
      isPending,
      error: loadError,
   } = useQuery({
      queryKey: ["brands"],
      queryFn: () => api<Brand[]>("/catalog/brands"),
   });

   const create = useMutation({
      mutationFn: (name: string) =>
         api<Brand>("/catalog/brands", { method: "POST", body: { name } }),
      onSuccess: (brand) => {
         // Listeyi beklemeden yeni markayı hemen seçenekler arasına koy, sonra sunucudan tazele.
         queryClient.setQueryData<Brand[]>(["brands"], (old) =>
            [...(old ?? []), brand].sort((a, b) =>
               a.name.localeCompare(b.name, "tr"),
            ),
         );
         queryClient.invalidateQueries({ queryKey: ["brands"] });
         onChange(brand.id);
         setAdding(false);
         setNewName("");
         setError(null);
      },
      onError: (e) =>
         setError(
            e instanceof ApiError
               ? e.message
               : "Bağlantı hatası. Lütfen tekrar deneyin.",
         ),
   });

   function submit() {
      const name = newName.trim();
      if (!name) return setError("Marka adı gerekli");
      setError(null);
      create.mutate(name);
   }

   return (
      <div className="space-y-2">
         <select
            id={id}
            className="h-9 w-full rounded-md border border-input bg-background px-3 text-sm"
            value={value}
            onChange={(e) => onChange(e.target.value)}
            disabled={isPending}
         >
            <option value="">Marka yok</option>
            {brands
               .filter((b) => b.active || b.id === value)
               .map((b) => (
                  <option key={b.id} value={b.id}>
                     {b.name}
                  </option>
               ))}
         </select>
         {loadError && (
            <p role="alert" className="text-sm text-destructive">
               Markalar yüklenemedi.
            </p>
         )}

         {adding ? (
            <div className="flex gap-2">
               <Input
                  aria-label="Yeni marka adı"
                  value={newName}
                  onChange={(e) => setNewName(e.target.value)}
                  onKeyDown={(e) => {
                     // Enter, ürün formunun tamamını göndermesin; yalnızca markayı eklesin.
                     if (e.key === "Enter") {
                        e.preventDefault();
                        submit();
                     }
                  }}
               />
               <Button
                  type="button"
                  onClick={submit}
                  disabled={create.isPending}
               >
                  Ekle
               </Button>
               <Button
                  type="button"
                  variant="outline"
                  onClick={() => {
                     setAdding(false);
                     setError(null);
                  }}
               >
                  Vazgeç
               </Button>
            </div>
         ) : (
            <Button
               type="button"
               variant="link"
               size="sm"
               className="px-0"
               onClick={() => setAdding(true)}
            >
               Yeni marka ekle
            </Button>
         )}
         {error && (
            <p role="alert" className="text-sm text-destructive">
               {error}
            </p>
         )}
      </div>
   );
}

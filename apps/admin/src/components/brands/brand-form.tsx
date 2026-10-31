"use client";

import { useState } from "react";
import { useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { z } from "zod";
import { api, ApiError } from "@/lib/api";
import type { Brand } from "@/lib/types";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";

const schema = z.object({
   name: z
      .string()
      .trim()
      .min(1, "Ad gerekli")
      .max(200, "En fazla 200 karakter"),
   active: z.boolean(),
});
type FormValues = z.infer<typeof schema>;

export function BrandForm({
   brand,
   onDone,
}: {
   brand?: Brand;
   onDone: () => void;
}) {
   const queryClient = useQueryClient();
   const [formError, setFormError] = useState<string | null>(null);
   const {
      register,
      handleSubmit,
      setError,
      formState: { errors },
   } = useForm<FormValues>({
      resolver: zodResolver(schema),
      defaultValues: { name: brand?.name ?? "", active: brand?.active ?? true },
   });

   const mutation = useMutation({
      mutationFn: (v: FormValues) =>
         brand
            ? api<Brand>(`/catalog/brands/${brand.id}`, {
                 method: "PUT",
                 body: { name: v.name.trim(), active: v.active },
              })
            : api<Brand>("/catalog/brands", {
                 method: "POST",
                 body: { name: v.name.trim() },
              }),
      onSuccess: () => {
         queryClient.invalidateQueries({ queryKey: ["brands"] });
         // Ürünlerde görünen marka adı değişmiş olabilir.
         queryClient.invalidateQueries({ queryKey: ["products"] });
         queryClient.invalidateQueries({ queryKey: ["product"] });
         onDone();
      },
      onError: (e) => {
         if (!(e instanceof ApiError))
            return setFormError("Bağlantı hatası. Lütfen tekrar deneyin.");
         if (e.code === "BRAND_EXISTS" || e.code === "INVALID_BRAND_NAME") {
            return setError("name", { message: e.message });
         }
         setFormError(e.message);
      },
   });

   return (
      <form
         noValidate
         className="space-y-4"
         onSubmit={handleSubmit((v) => {
            setFormError(null);
            mutation.mutate(v);
         })}
      >
         <div className="space-y-2">
            <Label htmlFor="brand-name">Marka adı</Label>
            <Input
               id="brand-name"
               aria-invalid={!!errors.name}
               {...register("name")}
            />
            {errors.name && (
               <p className="text-sm text-destructive">{errors.name.message}</p>
            )}
         </div>
         {brand && (
            <div className="flex items-center gap-2">
               <input
                  id="brand-active"
                  type="checkbox"
                  className="size-4"
                  {...register("active")}
               />
               <Label htmlFor="brand-active">
                  Aktif (pasif marka yeni ürünlere atanamaz)
               </Label>
            </div>
         )}
         {formError && (
            <p role="alert" className="text-sm text-destructive">
               {formError}
            </p>
         )}
         <div className="flex justify-end gap-2">
            <Button type="button" variant="outline" onClick={onDone}>
               Vazgeç
            </Button>
            <Button type="submit" disabled={mutation.isPending}>
               {mutation.isPending ? "Kaydediliyor..." : "Kaydet"}
            </Button>
         </div>
      </form>
   );
}

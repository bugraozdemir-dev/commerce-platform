"use client";

import { useState } from "react";
import { useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { z } from "zod";
import { api, ApiError } from "@/lib/api";
import type { Warehouse } from "@/lib/types";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";

// Kurallar backend'dekiyle aynı (WarehouseRequest). Asıl doğrulama yine backend'de.
const schema = z.object({
   code: z
      .string()
      .regex(/^[A-Z0-9_-]{2,20}$/, "2-20 karakter; büyük harf, rakam, _ ve -"),
   name: z
      .string()
      .trim()
      .min(1, "Ad gerekli")
      .max(200, "En fazla 200 karakter"),
   city: z.string().max(100, "En fazla 100 karakter"),
   addressLine: z.string().max(500, "En fazla 500 karakter"),
   active: z.boolean(),
});
type FormValues = z.infer<typeof schema>;

export function WarehouseForm({
   warehouse,
   onDone,
}: {
   warehouse?: Warehouse;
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
      defaultValues: {
         code: warehouse?.code ?? "",
         name: warehouse?.name ?? "",
         city: warehouse?.city ?? "",
         addressLine: warehouse?.addressLine ?? "",
         active: warehouse?.active ?? true,
      },
   });

   const mutation = useMutation({
      mutationFn: (v: FormValues) => {
         // Boş metni null olarak gönder (backend "yok" ile "boş"u ayırt etsin).
         const body = {
            code: v.code,
            name: v.name.trim(),
            city: v.city.trim() || null,
            addressLine: v.addressLine.trim() || null,
            active: v.active,
         };
         return warehouse
            ? api<Warehouse>(`/inventory/warehouses/${warehouse.id}`, {
                 method: "PUT",
                 body,
              })
            : api<Warehouse>("/inventory/warehouses", { method: "POST", body });
      },
      onSuccess: () => {
         queryClient.invalidateQueries({ queryKey: ["warehouses"] });
         onDone();
      },
      onError: (e) => {
         if (!(e instanceof ApiError)) {
            setFormError("Bağlantı hatası. Lütfen tekrar deneyin.");
         } else if (e.code === "WAREHOUSE_CODE_TAKEN") {
            setError("code", { message: e.message });
         } else if (e.fieldErrors) {
            // Backend alan bazlı hata döndürdüyse ilgili alanın altında göster.
            for (const [field, message] of Object.entries(e.fieldErrors)) {
               setError(field as keyof FormValues, { message });
            }
         } else {
            setFormError(e.message);
         }
      },
   });

   return (
      <form
         onSubmit={handleSubmit((v) => {
            setFormError(null);
            mutation.mutate(v);
         })}
         noValidate
         className="space-y-4"
      >
         <div className="space-y-2">
            <Label htmlFor="code">Depo kodu</Label>
            <Input
               id="code"
               className="uppercase"
               disabled={!!warehouse}
               aria-invalid={!!errors.code}
               {...register("code", {
                  setValueAs: (v: string) => v.trim().toUpperCase(),
               })}
            />
            {warehouse && (
               <p className="text-xs text-muted-foreground">
                  Kod oluşturulduktan sonra değiştirilemez.
               </p>
            )}
            {errors.code && (
               <p className="text-sm text-destructive">{errors.code.message}</p>
            )}
         </div>
         <div className="space-y-2">
            <Label htmlFor="name">Ad</Label>
            <Input
               id="name"
               aria-invalid={!!errors.name}
               {...register("name")}
            />
            {errors.name && (
               <p className="text-sm text-destructive">{errors.name.message}</p>
            )}
         </div>
         <div className="space-y-2">
            <Label htmlFor="city">Şehir</Label>
            <Input
               id="city"
               aria-invalid={!!errors.city}
               {...register("city")}
            />
            {errors.city && (
               <p className="text-sm text-destructive">{errors.city.message}</p>
            )}
         </div>
         <div className="space-y-2">
            <Label htmlFor="addressLine">Adres</Label>
            <Input
               id="addressLine"
               aria-invalid={!!errors.addressLine}
               {...register("addressLine")}
            />
            {errors.addressLine && (
               <p className="text-sm text-destructive">
                  {errors.addressLine.message}
               </p>
            )}
         </div>
         <div className="flex items-center gap-2">
            <input
               id="active"
               type="checkbox"
               className="size-4"
               {...register("active")}
            />
            <Label htmlFor="active">
               Aktif (pasif depoda stok işlemi yapılamaz)
            </Label>
         </div>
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

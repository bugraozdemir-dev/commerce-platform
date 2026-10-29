"use client";

import { useState } from "react";
import { useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { z } from "zod";
import { api, ApiError } from "@/lib/api";
import { minorToLiraInput, parseLiraToMinor } from "@/lib/money";
import type { Variant } from "@/lib/types";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";

const TAX_RATES = ["0", "1", "10", "20"]; // KDV oranlarını mali müşavirle doğrulayın.

const schema = z
   .object({
      sku: z
         .string()
         .regex(
            /^[A-Za-z0-9][A-Za-z0-9._-]{0,63}$/,
            "Harf, rakam, nokta, _ ve - (en çok 64)",
         ),
      name: z
         .string()
         .trim()
         .min(1, "Ad gerekli")
         .max(200, "En fazla 200 karakter"),
      price: z
         .string()
         .refine(
            (v) => parseLiraToMinor(v) !== null,
            "Geçerli tutar girin (örn. 199,90)",
         ),
      compareAt: z
         .string()
         .refine(
            (v) => v.trim() === "" || parseLiraToMinor(v) !== null,
            "Geçerli tutar girin",
         ),
      taxRate: z.string(),
      barcode: z.string().max(64, "En fazla 64 karakter"),
      weightGrams: z
         .string()
         .refine(
            (v) => v.trim() === "" || /^\d{1,7}$/.test(v.trim()),
            "Tam sayı girin",
         ),
      status: z.enum(["ACTIVE", "INACTIVE"]),
   })
   .superRefine((v, ctx) => {
      const price = parseLiraToMinor(v.price);
      const compare =
         v.compareAt.trim() === "" ? null : parseLiraToMinor(v.compareAt);
      if (price !== null && compare !== null && compare <= price) {
         ctx.addIssue({
            code: "custom",
            message: "Eski fiyat satış fiyatından büyük olmalı",
            path: ["compareAt"],
         });
      }
   });
type FormValues = z.infer<typeof schema>;

export function VariantForm({
   productId,
   variant,
   onDone,
}: {
   productId: string;
   variant?: Variant; // verilmezse yeni varyant
   onDone: () => void;
}) {
   const queryClient = useQueryClient();
   const [formError, setFormError] = useState<string | null>(null);
   const currentRate = variant ? String(variant.taxRatePercent) : "20";
   const rates = TAX_RATES.includes(currentRate)
      ? TAX_RATES
      : [...TAX_RATES, currentRate];

   const {
      register,
      handleSubmit,
      setError,
      formState: { errors },
   } = useForm<FormValues>({
      resolver: zodResolver(schema),
      defaultValues: {
         sku: variant?.sku ?? "",
         name: variant?.name ?? "",
         price: variant ? minorToLiraInput(variant.priceMinor) : "",
         compareAt:
            variant?.compareAtPriceMinor != null
               ? minorToLiraInput(variant.compareAtPriceMinor)
               : "",
         taxRate: currentRate,
         barcode: variant?.barcode ?? "",
         weightGrams:
            variant?.weightGrams != null ? String(variant.weightGrams) : "",
         status: variant?.status ?? "ACTIVE",
      },
   });

   const mutation = useMutation({
      mutationFn: (v: FormValues) => {
         const common = {
            name: v.name.trim(),
            priceMinor: parseLiraToMinor(v.price),
            compareAtPriceMinor:
               v.compareAt.trim() === "" ? null : parseLiraToMinor(v.compareAt),
            taxRatePercent: Number(v.taxRate),
            barcode: v.barcode.trim() || null,
            weightGrams:
               v.weightGrams.trim() === "" ? null : Number(v.weightGrams),
         };
         return variant
            ? api<Variant>(`/catalog/variants/${variant.id}`, {
                 method: "PUT",
                 // attributes'ı aynen geri gönder: gönderilmezse backend mevcut özellikleri siler.
                 body: {
                    ...common,
                    attributes: variant.attributes,
                    status: v.status,
                 },
              })
            : api<Variant>(`/catalog/products/${productId}/variants`, {
                 method: "POST",
                 body: { ...common, sku: v.sku.trim(), attributes: {} },
              });
      },
      onSuccess: () => {
         queryClient.invalidateQueries({ queryKey: ["product", productId] });
         onDone();
      },
      onError: (e) => {
         if (!(e instanceof ApiError))
            return setFormError("Bağlantı hatası. Lütfen tekrar deneyin.");
         if (e.code === "SKU_TAKEN")
            return setError("sku", { message: e.message });
         if (e.code === "INVALID_COMPARE_PRICE")
            return setError("compareAt", { message: e.message });
         setFormError(e.message);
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
         <div className="grid gap-4 sm:grid-cols-2">
            <div className="space-y-2">
               <Label htmlFor="v-sku">SKU</Label>
               <Input
                  id="v-sku"
                  className="font-mono"
                  disabled={!!variant}
                  aria-invalid={!!errors.sku}
                  {...register("sku")}
               />
               {variant && (
                  <p className="text-xs text-muted-foreground">
                     SKU değiştirilemez.
                  </p>
               )}
               {errors.sku && (
                  <p className="text-sm text-destructive">
                     {errors.sku.message}
                  </p>
               )}
            </div>
            <div className="space-y-2">
               <Label htmlFor="v-name">Varyant adı</Label>
               <Input
                  id="v-name"
                  aria-invalid={!!errors.name}
                  {...register("name")}
               />
               {errors.name && (
                  <p className="text-sm text-destructive">
                     {errors.name.message}
                  </p>
               )}
            </div>
            <div className="space-y-2">
               <Label htmlFor="v-price">Fiyat (TL, KDV dahil)</Label>
               <Input
                  id="v-price"
                  inputMode="decimal"
                  aria-invalid={!!errors.price}
                  {...register("price")}
               />
               {errors.price && (
                  <p className="text-sm text-destructive">
                     {errors.price.message}
                  </p>
               )}
            </div>
            <div className="space-y-2">
               <Label htmlFor="v-compare">Eski fiyat (TL, isteğe bağlı)</Label>
               <Input
                  id="v-compare"
                  inputMode="decimal"
                  aria-invalid={!!errors.compareAt}
                  {...register("compareAt")}
               />
               {errors.compareAt && (
                  <p className="text-sm text-destructive">
                     {errors.compareAt.message}
                  </p>
               )}
            </div>
            <div className="space-y-2">
               <Label htmlFor="v-tax">KDV oranı (%)</Label>
               <select
                  id="v-tax"
                  className="h-9 w-full rounded-md border border-input bg-background px-3 text-sm"
                  {...register("taxRate")}
               >
                  {rates.map((r) => (
                     <option key={r} value={r}>
                        %{r}
                     </option>
                  ))}
               </select>
            </div>
            <div className="space-y-2">
               <Label htmlFor="v-weight">Ağırlık (gram, isteğe bağlı)</Label>
               <Input
                  id="v-weight"
                  inputMode="numeric"
                  aria-invalid={!!errors.weightGrams}
                  {...register("weightGrams")}
               />
               {errors.weightGrams && (
                  <p className="text-sm text-destructive">
                     {errors.weightGrams.message}
                  </p>
               )}
            </div>
            <div className="space-y-2">
               <Label htmlFor="v-barcode">Barkod (isteğe bağlı)</Label>
               <Input
                  id="v-barcode"
                  aria-invalid={!!errors.barcode}
                  {...register("barcode")}
               />
               {errors.barcode && (
                  <p className="text-sm text-destructive">
                     {errors.barcode.message}
                  </p>
               )}
            </div>
            {variant && (
               <div className="space-y-2">
                  <Label htmlFor="v-status">Durum</Label>
                  <select
                     id="v-status"
                     className="h-9 w-full rounded-md border border-input bg-background px-3 text-sm"
                     {...register("status")}
                  >
                     <option value="ACTIVE">Aktif</option>
                     <option value="INACTIVE">Pasif</option>
                  </select>
               </div>
            )}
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

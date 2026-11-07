"use client";

import { useState } from "react";
import { useForm, useWatch } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { z } from "zod";
import { api, ApiError } from "@/lib/api";
import { formatMinor, minorToLiraInput, parseLiraToMinor } from "@/lib/money";
import type { ShippingMethod } from "@/lib/types";
import { FormField } from "@/components/form-field";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";

const TAX_RATES = ["0", "1", "10", "20"]; // KDV oranlarını mali müşavirle doğrulayın.
const CARRIERS = ["ARAS", "YURTICI", "MNG", "PTT", "SURAT", "UPS", "HEPSIJET"];

const int = (v: string, min: number, max: number) =>
   /^\d{1,7}$/.test(v.trim()) && Number(v) >= min && Number(v) <= max;

// Kurallar backend'dekiyle aynı (ShippingMethodRequest). Asıl doğrulama yine backend'de.
const schema = z
   .object({
      code: z
         .string()
         .regex(/^[A-Z0-9_]{2,30}$/, "2-30 karakter; büyük harf, rakam ve _"),
      name: z
         .string()
         .trim()
         .min(1, "Ad gerekli")
         .max(100, "En fazla 100 karakter"),
      carrierCode: z
         .string()
         .regex(/^[A-Z0-9_]{2,30}$/, "2-30 karakter; büyük harf, rakam ve _"),
      baseFee: z.string().refine((v) => {
         const m = parseLiraToMinor(v);
         return m !== null && m <= 100_000_000;
      }, "Geçerli tutar girin (örn. 59,90; en çok 1.000.000 TL)"),
      freeThreshold: z.string().refine((v) => {
         if (v.trim() === "") return true;
         const m = parseLiraToMinor(v);
         return m !== null && m > 0 && m <= 1_000_000_000;
      }, "Geçerli tutar girin ya da boş bırakın"),
      taxRate: z.string(),
      daysMin: z.string().refine((v) => int(v, 1, 60), "1-60 arası"),
      daysMax: z.string().refine((v) => int(v, 1, 60), "1-60 arası"),
      sortOrder: z.string().refine((v) => int(v, 0, 100000), "0-100000 arası"),
      active: z.boolean(),
      defaultMethod: z.boolean(),
   })
   .superRefine((v, ctx) => {
      if (
         int(v.daysMin, 1, 60) &&
         int(v.daysMax, 1, 60) &&
         Number(v.daysMax) < Number(v.daysMin)
      ) {
         ctx.addIssue({
            code: "custom",
            path: ["daysMax"],
            message: "En geç süre en erkenden küçük olamaz",
         });
      }
      if (v.defaultMethod && !v.active) {
         ctx.addIssue({
            code: "custom",
            path: ["defaultMethod"],
            message: "Varsayılan yöntem aktif olmalı",
         });
      }
   });
type FormValues = z.infer<typeof schema>;

export function ShippingForm({
   method,
   onDone,
}: {
   method?: ShippingMethod;
   onDone: () => void;
}) {
   const queryClient = useQueryClient();
   const [formError, setFormError] = useState<string | null>(null);
   const currentRate = method ? String(method.taxRatePercent) : "20";
   const rates = TAX_RATES.includes(currentRate)
      ? TAX_RATES
      : [...TAX_RATES, currentRate];

   const {
      register,
      control,
      handleSubmit,
      setError,
      formState: { errors },
   } = useForm<FormValues>({
      resolver: zodResolver(schema),
      defaultValues: {
         code: method?.code ?? "",
         name: method?.name ?? "",
         carrierCode: method?.carrierCode ?? "",
         baseFee: method ? minorToLiraInput(method.baseFeeMinor) : "",
         freeThreshold:
            method?.freeThresholdMinor != null
               ? minorToLiraInput(method.freeThresholdMinor)
               : "",
         taxRate: currentRate,
         daysMin: String(method?.estimatedDaysMin ?? 1),
         daysMax: String(method?.estimatedDaysMax ?? 3),
         sortOrder: String(method?.sortOrder ?? 0),
         active: method?.active ?? true,
         defaultMethod: method?.defaultMethod ?? false,
      },
   });

   const baseFee = useWatch({ control, name: "baseFee" });
   const freeThreshold = useWatch({ control, name: "freeThreshold" });
   const feeMinor = parseLiraToMinor(baseFee ?? "");
   const thresholdMinor =
      (freeThreshold ?? "").trim() === ""
         ? null
         : parseLiraToMinor(freeThreshold ?? "");

   const mutation = useMutation({
      mutationFn: (v: FormValues) => {
         const body = {
            code: method?.code ?? v.code, // kod oluşturulduktan sonra değişmez; güncellemede mevcut kod gönderilir
            name: v.name.trim(),
            carrierCode: v.carrierCode,
            baseFeeMinor: parseLiraToMinor(v.baseFee),
            freeThresholdMinor:
               v.freeThreshold.trim() === ""
                  ? null
                  : parseLiraToMinor(v.freeThreshold),
            taxRatePercent: Number(v.taxRate),
            estimatedDaysMin: Number(v.daysMin),
            estimatedDaysMax: Number(v.daysMax),
            sortOrder: Number(v.sortOrder),
            active: v.active,
            defaultMethod: v.defaultMethod,
         };
         return method
            ? api<ShippingMethod>(`/shipping-methods/${method.id}`, {
                 method: "PUT",
                 body,
              })
            : api<ShippingMethod>("/shipping-methods", {
                 method: "POST",
                 body,
              });
      },
      onSuccess: () => {
         queryClient.invalidateQueries({ queryKey: ["shipping-methods"] });
         onDone();
      },
      onError: (e) => {
         if (!(e instanceof ApiError))
            return setFormError("Bağlantı hatası. Lütfen tekrar deneyin.");
         if (e.code === "SHIPPING_CODE_TAKEN")
            return setError("code", { message: e.message });
         if (e.code === "INVALID_DELIVERY_DAYS")
            return setError("daysMax", { message: e.message });
         if (e.code === "INACTIVE_DEFAULT")
            return setError("defaultMethod", { message: e.message });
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
         <div className="grid gap-4 sm:grid-cols-2">
            <FormField
               id="s-code"
               label="Kod"
               error={errors.code?.message}
               hint={
                  method
                     ? "Kod oluşturulduktan sonra değiştirilemez."
                     : undefined
               }
            >
               <Input
                  id="s-code"
                  className="font-mono uppercase"
                  readOnly={!!method}
                  aria-invalid={!!errors.code}
                  {...register("code", {
                     setValueAs: (v: string) => v.trim().toUpperCase(),
                  })}
               />
            </FormField>
            <FormField
               id="s-name"
               label="Ad (müşteri görür)"
               error={errors.name?.message}
            >
               <Input
                  id="s-name"
                  aria-invalid={!!errors.name}
                  {...register("name")}
               />
            </FormField>
            <FormField
               id="s-carrier"
               label="Kargo firması kodu"
               error={errors.carrierCode?.message}
               hint="Kargo entegrasyonu bu koda göre doğru firmayı seçer."
            >
               <Input
                  id="s-carrier"
                  list="carrier-suggestions"
                  className="font-mono uppercase"
                  aria-invalid={!!errors.carrierCode}
                  {...register("carrierCode", {
                     setValueAs: (v: string) => v.trim().toUpperCase(),
                  })}
               />
               <datalist id="carrier-suggestions">
                  {CARRIERS.map((c) => (
                     <option key={c} value={c} />
                  ))}
               </datalist>
            </FormField>
            <FormField
               id="s-sort"
               label="Sıra"
               error={errors.sortOrder?.message}
               hint="Küçük sayı önce listelenir."
            >
               <Input
                  id="s-sort"
                  inputMode="numeric"
                  aria-invalid={!!errors.sortOrder}
                  {...register("sortOrder")}
               />
            </FormField>
            <FormField
               id="s-fee"
               label="Ücret (TL, KDV dahil)"
               error={errors.baseFee?.message}
            >
               <Input
                  id="s-fee"
                  inputMode="decimal"
                  placeholder="59,90"
                  aria-invalid={!!errors.baseFee}
                  {...register("baseFee")}
               />
            </FormField>
            <FormField
               id="s-free"
               label="Ücretsiz kargo eşiği (TL, isteğe bağlı)"
               error={errors.freeThreshold?.message}
               hint="İndirimli ara toplam bu tutara ulaşınca ücret 0 olur."
            >
               <Input
                  id="s-free"
                  inputMode="decimal"
                  placeholder="500"
                  aria-invalid={!!errors.freeThreshold}
                  {...register("freeThreshold")}
               />
            </FormField>
            <FormField
               id="s-tax"
               label="Kargo KDV oranı (%)"
               error={errors.taxRate?.message}
            >
               <select
                  id="s-tax"
                  className="h-9 w-full rounded-md border border-input bg-background px-3 text-sm"
                  {...register("taxRate")}
               >
                  {rates.map((r) => (
                     <option key={r} value={r}>
                        %{r}
                     </option>
                  ))}
               </select>
            </FormField>
            <div className="grid grid-cols-2 gap-3">
               <FormField
                  id="s-dmin"
                  label="Teslim (en erken, gün)"
                  error={errors.daysMin?.message}
               >
                  <Input
                     id="s-dmin"
                     inputMode="numeric"
                     aria-invalid={!!errors.daysMin}
                     {...register("daysMin")}
                  />
               </FormField>
               <FormField
                  id="s-dmax"
                  label="Teslim (en geç, gün)"
                  error={errors.daysMax?.message}
               >
                  <Input
                     id="s-dmax"
                     inputMode="numeric"
                     aria-invalid={!!errors.daysMax}
                     {...register("daysMax")}
                  />
               </FormField>
            </div>
         </div>

         <p className="rounded-md border p-3 text-sm text-muted-foreground">
            {feeMinor === null
               ? "Ücreti girin."
               : thresholdMinor
                 ? `Sepet ${formatMinor(thresholdMinor)} altındaysa ${formatMinor(feeMinor)}, ${formatMinor(thresholdMinor)} ve üzerindeyse ücretsiz.`
                 : `Her sepette ${formatMinor(feeMinor)} (ücretsiz kargo yok).`}
         </p>

         <div className="space-y-2">
            <div className="flex items-center gap-2">
               <input
                  id="s-active"
                  type="checkbox"
                  className="size-4"
                  {...register("active")}
               />
               <Label htmlFor="s-active">
                  Aktif (pasif yöntem müşteriye sunulmaz)
               </Label>
            </div>
            <div className="flex items-center gap-2">
               <input
                  id="s-default"
                  type="checkbox"
                  className="size-4"
                  {...register("defaultMethod")}
               />
               <Label htmlFor="s-default">
                  Varsayılan (checkout&apos;ta önceden seçili gelir; öncekinin
                  bayrağı kalkar)
               </Label>
            </div>
            {errors.defaultMethod && (
               <p className="text-sm text-destructive">
                  {errors.defaultMethod.message}
               </p>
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

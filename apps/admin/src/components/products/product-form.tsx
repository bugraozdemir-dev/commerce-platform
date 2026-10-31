"use client";

import { useEffect, useState } from "react";
import { useRouter } from "next/navigation";
import { useFieldArray, useForm, useWatch } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { z } from "zod";
import { api, ApiError } from "@/lib/api";
import { parseLiraToMinor } from "@/lib/money";
import { slugify } from "@/lib/slug";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { BrandSelect } from "../brands/brand-select";
import { CategoryPicker } from "@/components/categories/category-picker";

const variantSchema = z.object({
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
});

const schema = z
   .object({
      name: z
         .string()
         .trim()
         .min(1, "Ad gerekli")
         .max(300, "En fazla 300 karakter"),
      slug: z
         .string()
         .regex(
            /^[a-z0-9]+(?:-[a-z0-9]+)*$/,
            "Küçük harf, rakam ve tire içermeli",
         )
         .max(300),
      brandId: z.string(),
      categoryIds: z.array(z.string()),
      description: z.string().max(10000, "En fazla 10000 karakter"),
      variants: z.array(variantSchema).min(1, "En az bir varyant gerekli"),
   })
   .superRefine((val, ctx) => {
      const seen = new Set<string>();
      val.variants.forEach((v, i) => {
         const sku = v.sku.trim().toLowerCase();
         if (sku && seen.has(sku)) {
            ctx.addIssue({
               code: "custom",
               message: "Bu SKU formda tekrar ediyor",
               path: ["variants", i, "sku"],
            });
         }
         seen.add(sku);
         const price = parseLiraToMinor(v.price);
         const compare =
            v.compareAt.trim() === "" ? null : parseLiraToMinor(v.compareAt);
         if (price !== null && compare !== null && compare <= price) {
            ctx.addIssue({
               code: "custom",
               message: "Karşılaştırma fiyatı satış fiyatından büyük olmalı",
               path: ["variants", i, "compareAt"],
            });
         }
      });
   });
type FormValues = z.infer<typeof schema>;

const emptyVariant = {
   sku: "",
   name: "",
   price: "",
   compareAt: "",
   taxRate: "20",
   barcode: "",
   weightGrams: "",
};
const TAX_RATES = ["0", "1", "10", "20"]; // KDV oranları; güncel oranları mali müşavirle doğrulayın.

export function ProductForm() {
   const router = useRouter();
   const queryClient = useQueryClient();
   const [formError, setFormError] = useState<string | null>(null);

   const {
      register,
      control,
      handleSubmit,
      setValue,
      setError,
      formState: { errors, dirtyFields },
   } = useForm<FormValues>({
      resolver: zodResolver(schema),
      defaultValues: {
         name: "",
         slug: "",
         brandId: "",
         categoryIds: [],
         description: "",
         variants: [emptyVariant],
      },
   });
   const { fields, append, remove } = useFieldArray({
      control,
      name: "variants",
   });

   // Slug, kullanıcı elle değiştirene kadar addan otomatik üretilir.
   const nameValue = useWatch({ control, name: "name" });
   const brandId = useWatch({ control, name: "brandId" });
   const categoryIds = useWatch({ control, name: "categoryIds" });
   useEffect(() => {
      if (!dirtyFields.slug) setValue("slug", slugify(nameValue ?? ""));
   }, [nameValue, dirtyFields.slug, setValue]);

   const mutation = useMutation({
      mutationFn: (v: FormValues) =>
         api("/catalog/products", {
            method: "POST",
            body: {
               name: v.name.trim(),
               slug: v.slug,
               brandId: v.brandId.trim() || null,
               description: v.description.trim() || null,
               categoryIds: v.categoryIds,
               variants: v.variants.map((x) => ({
                  sku: x.sku.trim(),
                  name: x.name.trim(),
                  attributes: {},
                  priceMinor: parseLiraToMinor(x.price),
                  compareAtPriceMinor:
                     x.compareAt.trim() === ""
                        ? null
                        : parseLiraToMinor(x.compareAt),
                  taxRatePercent: Number(x.taxRate),
                  barcode: x.barcode.trim() || null,
                  weightGrams:
                     x.weightGrams.trim() === "" ? null : Number(x.weightGrams),
               })),
            },
         }),
      onSuccess: () => {
         queryClient.invalidateQueries({ queryKey: ["products"] });
         router.push("/products");
      },
      onError: (e, submitted) => {
         if (!(e instanceof ApiError))
            return setFormError("Bağlantı hatası. Lütfen tekrar deneyin.");
         if (e.code === "SLUG_TAKEN")
            return setError("slug", { message: e.message });
         if (e.code === "SKU_TAKEN" || e.code === "DUPLICATE_SKU_IN_REQUEST") {
            // Mesajın sonundaki SKU'dan hangi varyant olduğunu bul, hatayı onun altında göster.
            const index = submitted.variants.findIndex((v) =>
               e.message.endsWith(v.sku.trim()),
            );
            if (index >= 0)
               return setError(`variants.${index}.sku`, { message: e.message });
         }
         const details = e.fieldErrors
            ? Object.values(e.fieldErrors).join(" ")
            : "";
         setFormError(`${e.message} ${details}`.trim());
      },
   });

   return (
      <form
         onSubmit={handleSubmit((v) => {
            setFormError(null);
            mutation.mutate(v);
         })}
         noValidate
         className="max-w-3xl space-y-6"
      >
         <Card>
            <CardHeader>
               <CardTitle>Ürün bilgileri</CardTitle>
            </CardHeader>
            <CardContent className="space-y-4">
               <div className="space-y-2">
                  <Label htmlFor="name">Ad</Label>
                  <Input
                     id="name"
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
                  <Label htmlFor="slug">Slug (adres)</Label>
                  <Input
                     id="slug"
                     className="font-mono"
                     aria-invalid={!!errors.slug}
                     {...register("slug")}
                  />
                  <p className="text-xs text-muted-foreground">
                     Üründen otomatik üretilir; istersen değiştirebilirsin.
                  </p>
                  {errors.slug && (
                     <p className="text-sm text-destructive">
                        {errors.slug.message}
                     </p>
                  )}
               </div>
               <div className="space-y-2">
                  <Label htmlFor="brandId">Marka</Label>
                  <BrandSelect
                     id="brandId"
                     value={brandId ?? ""}
                     onChange={(v) =>
                        setValue("brandId", v, { shouldDirty: true })
                     }
                  />
               </div>
               <div className="space-y-2">
                  <Label>Kategoriler</Label>
                  <CategoryPicker
                     value={categoryIds ?? []}
                     onChange={(ids) =>
                        setValue("categoryIds", ids, { shouldDirty: true })
                     }
                  />
               </div>
               <div className="space-y-2">
                  <Label htmlFor="description">Açıklama</Label>
                  <textarea
                     id="description"
                     rows={4}
                     className="w-full rounded-md border border-input bg-background px-3 py-2 text-sm"
                     aria-invalid={!!errors.description}
                     {...register("description")}
                  />
                  {errors.description && (
                     <p className="text-sm text-destructive">
                        {errors.description.message}
                     </p>
                  )}
               </div>
            </CardContent>
         </Card>

         <div className="space-y-4">
            <div className="flex items-center justify-between">
               <h2 className="text-lg font-semibold">Varyantlar</h2>
               <Button
                  type="button"
                  variant="outline"
                  size="sm"
                  onClick={() => append(emptyVariant)}
               >
                  Varyant ekle
               </Button>
            </div>
            <p className="text-sm text-muted-foreground">
               Satılan birim varyanttır (SKU). Fiyatlar KDV dahil, TL
               cinsindendir. Örn: 199,90
            </p>

            {fields.map((field, i) => {
               const ve = errors.variants?.[i];
               return (
                  <Card key={field.id}>
                     <CardHeader className="flex-row items-center justify-between space-y-0">
                        <CardTitle className="text-base">
                           Varyant {i + 1}
                        </CardTitle>
                        <Button
                           type="button"
                           variant="ghost"
                           size="sm"
                           disabled={fields.length === 1}
                           onClick={() => remove(i)}
                        >
                           Kaldır
                        </Button>
                     </CardHeader>
                     <CardContent className="grid gap-4 sm:grid-cols-2">
                        <div className="space-y-2">
                           <Label htmlFor={`sku-${i}`}>SKU</Label>
                           <Input
                              id={`sku-${i}`}
                              className="font-mono"
                              aria-invalid={!!ve?.sku}
                              {...register(`variants.${i}.sku`)}
                           />
                           {ve?.sku && (
                              <p className="text-sm text-destructive">
                                 {ve.sku.message}
                              </p>
                           )}
                        </div>
                        <div className="space-y-2">
                           <Label htmlFor={`vname-${i}`}>Varyant adı</Label>
                           <Input
                              id={`vname-${i}`}
                              placeholder="Kırmızı / M"
                              aria-invalid={!!ve?.name}
                              {...register(`variants.${i}.name`)}
                           />
                           {ve?.name && (
                              <p className="text-sm text-destructive">
                                 {ve.name.message}
                              </p>
                           )}
                        </div>
                        <div className="space-y-2">
                           <Label htmlFor={`price-${i}`}>
                              Fiyat (TL, KDV dahil)
                           </Label>
                           <Input
                              id={`price-${i}`}
                              inputMode="decimal"
                              placeholder="199,90"
                              aria-invalid={!!ve?.price}
                              {...register(`variants.${i}.price`)}
                           />
                           {ve?.price && (
                              <p className="text-sm text-destructive">
                                 {ve.price.message}
                              </p>
                           )}
                        </div>
                        <div className="space-y-2">
                           <Label htmlFor={`compare-${i}`}>
                              Eski fiyat (TL, isteğe bağlı)
                           </Label>
                           <Input
                              id={`compare-${i}`}
                              inputMode="decimal"
                              placeholder="249,90"
                              aria-invalid={!!ve?.compareAt}
                              {...register(`variants.${i}.compareAt`)}
                           />
                           {ve?.compareAt && (
                              <p className="text-sm text-destructive">
                                 {ve.compareAt.message}
                              </p>
                           )}
                        </div>
                        <div className="space-y-2">
                           <Label htmlFor={`tax-${i}`}>KDV oranı (%)</Label>
                           <select
                              id={`tax-${i}`}
                              className="h-9 w-full rounded-md border border-input bg-background px-3 text-sm"
                              {...register(`variants.${i}.taxRate`)}
                           >
                              {TAX_RATES.map((r) => (
                                 <option key={r} value={r}>
                                    %{r}
                                 </option>
                              ))}
                           </select>
                        </div>
                        <div className="space-y-2">
                           <Label htmlFor={`weight-${i}`}>
                              Ağırlık (gram, isteğe bağlı)
                           </Label>
                           <Input
                              id={`weight-${i}`}
                              inputMode="numeric"
                              aria-invalid={!!ve?.weightGrams}
                              {...register(`variants.${i}.weightGrams`)}
                           />
                           {ve?.weightGrams && (
                              <p className="text-sm text-destructive">
                                 {ve.weightGrams.message}
                              </p>
                           )}
                        </div>
                        <div className="space-y-2 sm:col-span-2">
                           <Label htmlFor={`barcode-${i}`}>
                              Barkod (isteğe bağlı)
                           </Label>
                           <Input
                              id={`barcode-${i}`}
                              aria-invalid={!!ve?.barcode}
                              {...register(`variants.${i}.barcode`)}
                           />
                           {ve?.barcode && (
                              <p className="text-sm text-destructive">
                                 {ve.barcode.message}
                              </p>
                           )}
                        </div>
                     </CardContent>
                  </Card>
               );
            })}
         </div>

         {formError && (
            <p role="alert" className="text-sm text-destructive">
               {formError}
            </p>
         )}
         <div className="flex gap-2">
            <Button type="submit" disabled={mutation.isPending}>
               {mutation.isPending ? "Kaydediliyor..." : "Ürünü oluştur"}
            </Button>
            <Button
               type="button"
               variant="outline"
               onClick={() => router.push("/products")}
            >
               Vazgeç
            </Button>
         </div>
      </form>
   );
}

"use client";

import { useState } from "react";
import { useForm, useWatch } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { z } from "zod";
import { api, ApiError } from "@/lib/api";
import type { ProductDetail } from "@/lib/types";
import { BrandSelect } from "@/components/brands/brand-select";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { CategoryPicker } from "@/components/categories/category-picker";

const schema = z.object({
   name: z
      .string()
      .trim()
      .min(1, "Ad gerekli")
      .max(300, "En fazla 300 karakter"),
   slug: z
      .string()
      .regex(/^[a-z0-9]+(?:-[a-z0-9]+)*$/, "Küçük harf, rakam ve tire içermeli")
      .max(300),
   brandId: z.string(),
   categoryIds: z.array(z.string()),
   description: z.string().max(10000, "En fazla 10000 karakter"),
   status: z.enum(["DRAFT", "ACTIVE", "ARCHIVED"]),
});
type FormValues = z.infer<typeof schema>;

export function ProductInfoForm({ product }: { product: ProductDetail }) {
   const queryClient = useQueryClient();
   const [formError, setFormError] = useState<string | null>(null);
   const [saved, setSaved] = useState(false);

   const {
      register,
      control,
      handleSubmit,
      setValue,
      setError,
      formState: { errors },
   } = useForm<FormValues>({
      resolver: zodResolver(schema),
      defaultValues: {
         name: product.name,
         slug: product.slug,
         brandId: product.brandId ?? "",
         categoryIds: product.categoryIds,
         description: product.description ?? "",
         status: product.status,
      },
   });
   const brandId = useWatch({ control, name: "brandId" });
   const categoryIds = useWatch({ control, name: "categoryIds" });
   const mutation = useMutation({
      mutationFn: (v: FormValues) =>
         api<ProductDetail>(`/catalog/products/${product.id}`, {
            method: "PUT",
            body: {
               name: v.name.trim(),
               slug: v.slug,
               description: v.description.trim() || null,
               brandId: v.brandId || null,
               status: v.status,
               categoryIds: v.categoryIds,
            },
         }),
      onSuccess: (updated) => {
         queryClient.setQueryData(["product", product.id], updated);
         queryClient.invalidateQueries({ queryKey: ["products"] });
         setSaved(true);
      },
      onError: (e) => {
         if (!(e instanceof ApiError))
            return setFormError("Bağlantı hatası. Lütfen tekrar deneyin.");
         if (e.code === "SLUG_TAKEN")
            return setError("slug", { message: e.message });
         if (e.code === "NO_ACTIVE_VARIANT")
            return setError("status", { message: e.message });
         setFormError(e.message);
      },
   });

   return (
      <form
         onChange={() => setSaved(false)}
         onSubmit={handleSubmit((v) => {
            setFormError(null);
            setSaved(false);
            mutation.mutate(v);
         })}
         noValidate
      >
         <Card className="max-w-3xl">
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
                     Düzenlerken otomatik değişmez. Yayındaki bir ürünün
                     adresini değiştirmek bağlantıları bozabilir.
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
                     onChange={(v) => {
                        setValue("brandId", v, { shouldDirty: true });
                        setSaved(false);
                     }}
                  />
               </div>
               <div className="space-y-2">
                  <Label>Kategoriler</Label>
                  <CategoryPicker
                     value={categoryIds ?? []}
                     onChange={(ids) => {
                        setValue("categoryIds", ids, { shouldDirty: true });
                        setSaved(false);
                     }}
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
               <div className="space-y-2">
                  <Label htmlFor="status">Durum</Label>
                  <select
                     id="status"
                     className="h-9 w-full rounded-md border border-input bg-background px-3 text-sm"
                     aria-invalid={!!errors.status}
                     {...register("status")}
                  >
                     <option value="DRAFT">Taslak</option>
                     <option value="ACTIVE">Yayında</option>
                     <option value="ARCHIVED">Arşiv</option>
                  </select>
                  <p className="text-xs text-muted-foreground">
                     Yayınlamak için en az bir aktif varyant gerekir.
                  </p>
                  {errors.status && (
                     <p className="text-sm text-destructive">
                        {errors.status.message}
                     </p>
                  )}
               </div>
               {formError && (
                  <p role="alert" className="text-sm text-destructive">
                     {formError}
                  </p>
               )}
               <div className="flex items-center gap-3">
                  <Button type="submit" disabled={mutation.isPending}>
                     {mutation.isPending ? "Kaydediliyor..." : "Kaydet"}
                  </Button>
                  {saved && (
                     <p role="status" className="text-sm text-muted-foreground">
                        Kaydedildi.
                     </p>
                  )}
               </div>
            </CardContent>
         </Card>
      </form>
   );
}

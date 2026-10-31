"use client";

import { useEffect, useState } from "react";
import { useForm, useWatch } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { z } from "zod";
import { api, ApiError } from "@/lib/api";
import { descendantIds, flattenTree } from "@/lib/category-tree";
import { slugify } from "@/lib/slug";
import type { Category } from "@/lib/types";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";

const schema = z.object({
   name: z
      .string()
      .trim()
      .min(1, "Ad gerekli")
      .max(200, "En fazla 200 karakter"),
   slug: z
      .string()
      .regex(/^[a-z0-9]+(?:-[a-z0-9]+)*$/, "Küçük harf, rakam ve tire içermeli")
      .max(200),
   parentId: z.string(),
   sortOrder: z
      .string()
      .refine(
         (v) => /^\d{1,6}$/.test(v.trim()) && Number(v) <= 100000,
         "0-100000 arası tam sayı",
      ),
   active: z.boolean(),
});
type FormValues = z.infer<typeof schema>;

export function CategoryForm({
   category,
   all,
   onDone,
}: {
   category?: Category; // verilmezse yeni kategori
   all: Category[];
   onDone: () => void;
}) {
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
         name: category?.name ?? "",
         slug: category?.slug ?? "",
         parentId: category?.parentId ?? "",
         sortOrder: String(category?.sortOrder ?? 0),
         active: category?.active ?? true,
      },
   });

   // Yalnızca yeni kategoride: slug, elle değiştirilene kadar addan üretilir.
   const nameValue = useWatch({ control, name: "name" });
   useEffect(() => {
      if (!category && !dirtyFields.slug)
         setValue("slug", slugify(nameValue ?? ""));
   }, [category, nameValue, dirtyFields.slug, setValue]);

   // Üst kategori seçeneklerinden kendisi ve alt dalı çıkarılır (döngü engeli; asıl koruma backend'de).
   const blocked = category
      ? new Set([category.id, ...descendantIds(all, category.id)])
      : new Set<string>();
   const parentOptions = flattenTree(all).filter((c) => !blocked.has(c.id));

   const mutation = useMutation({
      mutationFn: (v: FormValues) => {
         const body = {
            name: v.name.trim(),
            slug: v.slug,
            parentId: v.parentId || null,
            sortOrder: Number(v.sortOrder),
            active: v.active,
         };
         return category
            ? api<Category>(`/catalog/categories/${category.id}`, {
                 method: "PUT",
                 body,
              })
            : api<Category>("/catalog/categories", { method: "POST", body });
      },
      onSuccess: () => {
         queryClient.invalidateQueries({ queryKey: ["categories"] });
         onDone();
      },
      onError: (e) => {
         if (!(e instanceof ApiError))
            return setFormError("Bağlantı hatası. Lütfen tekrar deneyin.");
         if (e.code === "SLUG_TAKEN")
            return setError("slug", { message: e.message });
         if (e.code === "CATEGORY_CYCLE" || e.code === "PARENT_NOT_FOUND") {
            return setError("parentId", { message: e.message });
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
            <Label htmlFor="c-name">Ad</Label>
            <Input
               id="c-name"
               aria-invalid={!!errors.name}
               {...register("name")}
            />
            {errors.name && (
               <p className="text-sm text-destructive">{errors.name.message}</p>
            )}
         </div>
         <div className="space-y-2">
            <Label htmlFor="c-slug">Slug (adres)</Label>
            <Input
               id="c-slug"
               className="font-mono"
               aria-invalid={!!errors.slug}
               {...register("slug")}
            />
            {errors.slug && (
               <p className="text-sm text-destructive">{errors.slug.message}</p>
            )}
         </div>
         <div className="space-y-2">
            <Label htmlFor="c-parent">Üst kategori</Label>
            <select
               id="c-parent"
               className="h-9 w-full rounded-md border border-input bg-background px-3 text-sm"
               aria-invalid={!!errors.parentId}
               {...register("parentId")}
            >
               <option value="">Yok (ana kategori)</option>
               {parentOptions.map((c) => (
                  <option key={c.id} value={c.id}>
                     {"— ".repeat(c.depth)}
                     {c.name}
                  </option>
               ))}
            </select>
            {errors.parentId && (
               <p className="text-sm text-destructive">
                  {errors.parentId.message}
               </p>
            )}
         </div>
         <div className="space-y-2">
            <Label htmlFor="c-order">Sıra</Label>
            <Input
               id="c-order"
               inputMode="numeric"
               aria-invalid={!!errors.sortOrder}
               {...register("sortOrder")}
            />
            <p className="text-xs text-muted-foreground">
               Küçük sayı önce gelir. Aynı sırada ada göre dizilir.
            </p>
            {errors.sortOrder && (
               <p className="text-sm text-destructive">
                  {errors.sortOrder.message}
               </p>
            )}
         </div>
         <div className="flex items-center gap-2">
            <input
               id="c-active"
               type="checkbox"
               className="size-4"
               {...register("active")}
            />
            <Label htmlFor="c-active">Aktif</Label>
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

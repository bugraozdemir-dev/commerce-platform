"use client";

import { useQuery } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { flattenTree } from "@/lib/category-tree";
import type { Category } from "@/lib/types";

export function CategoryPicker({
   value,
   onChange,
}: {
   value: string[];
   onChange: (ids: string[]) => void;
}) {
   const { data, isPending, error } = useQuery({
      queryKey: ["categories"],
      queryFn: () => api<Category[]>("/catalog/categories"),
   });

   if (isPending)
      return (
         <p className="text-sm text-muted-foreground">
            Kategoriler yükleniyor...
         </p>
      );
   if (error) {
      return (
         <p role="alert" className="text-sm text-destructive">
            Kategoriler yüklenemedi.
         </p>
      );
   }
   if (data.length === 0) {
      return (
         <p className="text-sm text-muted-foreground">
            Henüz kategori yok. Önce Kategoriler sayfasından ekleyin.
         </p>
      );
   }

   const toggle = (id: string, checked: boolean) =>
      onChange(checked ? [...value, id] : value.filter((v) => v !== id));

   return (
      <div className="max-h-48 space-y-1 overflow-y-auto rounded-md border p-2">
         {flattenTree(data).map((c) => (
            <label
               key={c.id}
               className="flex items-center gap-2 text-sm"
               style={{ paddingLeft: `${c.depth * 1.25}rem` }}
            >
               <input
                  type="checkbox"
                  className="size-4"
                  checked={value.includes(c.id)}
                  onChange={(e) => toggle(c.id, e.target.checked)}
               />
               {c.name}
               {!c.active && (
                  <span className="text-xs text-muted-foreground">(pasif)</span>
               )}
            </label>
         ))}
      </div>
   );
}

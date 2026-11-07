"use client";

import { useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { flattenTree } from "@/lib/category-tree";
import { targetTypeLabels } from "@/lib/labels";
import type {
   Brand,
   Category,
   PageResponse,
   ProductDetail,
   ProductSummary,
   PromotionTarget,
   TargetType,
} from "@/lib/types";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";

function ProductSearch({ onPick }: { onPick: (p: ProductSummary) => void }) {
   const [input, setInput] = useState("");
   const [q, setQ] = useState("");
   const results = useQuery({
      queryKey: ["product-search", q],
      queryFn: () =>
         api<PageResponse<ProductSummary>>(
            `/catalog/products?q=${encodeURIComponent(q)}&size=8`,
         ),
      enabled: q.length >= 2,
   });

   return (
      <div className="space-y-2">
         <div className="flex gap-2">
            <Input
               aria-label="Ürün ara"
               placeholder="Ürün adı (en az 2 harf)"
               value={input}
               onChange={(e) => setInput(e.target.value)}
               onKeyDown={(e) => {
                  if (e.key === "Enter") {
                     e.preventDefault();
                     setQ(input.trim());
                  }
               }}
            />
            <Button
               type="button"
               variant="outline"
               onClick={() => setQ(input.trim())}
            >
               Ara
            </Button>
         </div>
         {results.isPending && q.length >= 2 && (
            <p className="text-sm text-muted-foreground">Aranıyor...</p>
         )}
         {results.isError && (
            <p role="alert" className="text-sm text-destructive">
               Arama başarısız.
            </p>
         )}
         {results.data && results.data.items.length === 0 && (
            <p className="text-sm text-muted-foreground">Eşleşen ürün yok.</p>
         )}
         <ul className="space-y-1">
            {results.data?.items.map((p) => (
               <li key={p.id}>
                  <Button
                     type="button"
                     variant="ghost"
                     size="sm"
                     className="h-auto w-full justify-start py-1 text-left"
                     onClick={() => onPick(p)}
                  >
                     {p.name}{" "}
                     <span className="ml-2 font-mono text-xs text-muted-foreground">
                        {p.slug}
                     </span>
                  </Button>
               </li>
            ))}
         </ul>
      </div>
   );
}

function VariantPicker({
   product,
   onAdd,
   onBack,
}: {
   product: ProductSummary;
   onAdd: (t: PromotionTarget) => void;
   onBack: () => void;
}) {
   const detail = useQuery({
      queryKey: ["product", product.id],
      queryFn: () => api<ProductDetail>(`/catalog/products/${product.id}`),
   });
   return (
      <div className="space-y-2">
         <div className="flex items-center justify-between text-sm">
            <span className="font-medium">{product.name}</span>
            <Button type="button" variant="link" size="sm" onClick={onBack}>
               Başka ürün
            </Button>
         </div>
         {detail.isPending && (
            <p className="text-sm text-muted-foreground">
               Varyantlar yükleniyor...
            </p>
         )}
         {detail.isError && (
            <p role="alert" className="text-sm text-destructive">
               Varyantlar yüklenemedi.
            </p>
         )}
         <ul className="space-y-1">
            {detail.data?.variants.map((v) => (
               <li
                  key={v.id}
                  className="flex items-center justify-between gap-2 text-sm"
               >
                  <span>
                     <span className="font-mono text-xs">{v.sku}</span> ·{" "}
                     {v.name}
                  </span>
                  <Button
                     type="button"
                     variant="outline"
                     size="sm"
                     onClick={() =>
                        onAdd({
                           type: "VARIANT",
                           id: v.id,
                           name: `${v.sku} · ${product.name} · ${v.name}`,
                        })
                     }
                  >
                     Ekle
                  </Button>
               </li>
            ))}
         </ul>
      </div>
   );
}

export function TargetEditor({
   value,
   onChange,
}: {
   value: PromotionTarget[];
   onChange: (t: PromotionTarget[]) => void;
}) {
   const [type, setType] = useState<TargetType>("BRAND");
   const [selected, setSelected] = useState("");
   const [variantProduct, setVariantProduct] = useState<ProductSummary | null>(
      null,
   );

   const brands = useQuery({
      queryKey: ["brands"],
      queryFn: () => api<Brand[]>("/catalog/brands"),
      enabled: type === "BRAND",
   });
   const categories = useQuery({
      queryKey: ["categories"],
      queryFn: () => api<Category[]>("/catalog/categories"),
      enabled: type === "CATEGORY",
   });

   const add = (t: PromotionTarget) => {
      if (!value.some((x) => x.type === t.type && x.id === t.id))
         onChange([...value, t]);
   };

   return (
      <div className="space-y-3">
         {value.length === 0 ? (
            <p className="text-sm text-muted-foreground">
               Hedef seçilmedi: kampanya <strong>tüm ürünlere</strong>{" "}
               uygulanır.
            </p>
         ) : (
            <ul className="flex flex-wrap gap-2">
               {value.map((t) => (
                  <li
                     key={`${t.type}:${t.id}`}
                     className="flex items-center gap-1 rounded-full border px-3 py-1 text-sm"
                  >
                     <span className="text-xs text-muted-foreground">
                        {targetTypeLabels[t.type].split(" ")[0]}:
                     </span>{" "}
                     {t.name ?? t.id.slice(0, 8)}
                     <button
                        type="button"
                        aria-label={`${t.name ?? "Hedef"} hedefini kaldır`}
                        className="ml-1 text-muted-foreground hover:text-foreground"
                        onClick={() =>
                           onChange(
                              value.filter(
                                 (x) => !(x.type === t.type && x.id === t.id),
                              ),
                           )
                        }
                     >
                        ×
                     </button>
                  </li>
               ))}
            </ul>
         )}

         <div className="space-y-2 rounded-md border p-3">
            <Label htmlFor="target-type">Hedef ekle</Label>
            <select
               id="target-type"
               className="h-9 w-full rounded-md border border-input bg-background px-3 text-sm"
               value={type}
               onChange={(e) => {
                  setType(e.target.value as TargetType);
                  setSelected("");
                  setVariantProduct(null);
               }}
            >
               {Object.entries(targetTypeLabels).map(([v, text]) => (
                  <option key={v} value={v}>
                     {text}
                  </option>
               ))}
            </select>

            {type === "BRAND" && (
               <div className="flex gap-2">
                  <select
                     aria-label="Marka seç"
                     className="h-9 flex-1 rounded-md border border-input bg-background px-3 text-sm"
                     value={selected}
                     onChange={(e) => setSelected(e.target.value)}
                  >
                     <option value="">Marka seçin</option>
                     {(brands.data ?? []).map((b) => (
                        <option key={b.id} value={b.id}>
                           {b.name}
                        </option>
                     ))}
                  </select>
                  <Button
                     type="button"
                     variant="outline"
                     disabled={!selected}
                     onClick={() => {
                        const b = brands.data?.find((x) => x.id === selected);
                        if (b) add({ type: "BRAND", id: b.id, name: b.name });
                        setSelected("");
                     }}
                  >
                     Ekle
                  </Button>
               </div>
            )}

            {type === "CATEGORY" && (
               <div className="flex gap-2">
                  <select
                     aria-label="Kategori seç"
                     className="h-9 flex-1 rounded-md border border-input bg-background px-3 text-sm"
                     value={selected}
                     onChange={(e) => setSelected(e.target.value)}
                  >
                     <option value="">Kategori seçin</option>
                     {flattenTree(categories.data ?? []).map((c) => (
                        <option key={c.id} value={c.id}>
                           {"— ".repeat(c.depth)}
                           {c.name}
                        </option>
                     ))}
                  </select>
                  <Button
                     type="button"
                     variant="outline"
                     disabled={!selected}
                     onClick={() => {
                        const c = categories.data?.find(
                           (x) => x.id === selected,
                        );
                        if (c)
                           add({ type: "CATEGORY", id: c.id, name: c.name });
                        setSelected("");
                     }}
                  >
                     Ekle
                  </Button>
               </div>
            )}

            {type === "PRODUCT" && (
               <ProductSearch
                  onPick={(p) =>
                     add({ type: "PRODUCT", id: p.id, name: p.name })
                  }
               />
            )}

            {type === "VARIANT" &&
               (variantProduct ? (
                  <VariantPicker
                     product={variantProduct}
                     onAdd={add}
                     onBack={() => setVariantProduct(null)}
                  />
               ) : (
                  <ProductSearch onPick={setVariantProduct} />
               ))}
         </div>
      </div>
   );
}

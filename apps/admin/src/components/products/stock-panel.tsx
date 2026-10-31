"use client";

import { useState } from "react";
import Link from "next/link";
import { useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { z } from "zod";
import { api, ApiError } from "@/lib/api";
import type {
   StockAdjustmentResult,
   StockLevel,
   Variant,
   Warehouse,
} from "@/lib/types";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import {
   Table,
   TableBody,
   TableCell,
   TableHead,
   TableHeader,
   TableRow,
} from "@/components/ui/table";

const REASONS = [
   { value: "INITIAL_STOCK", label: "İlk stok", sign: "+" },
   { value: "RECEIVED", label: "Mal kabul", sign: "+" },
   { value: "FOUND", label: "Bulundu", sign: "+" },
   { value: "CORRECTION", label: "Sayım düzeltmesi", sign: "±" },
   { value: "DAMAGED", label: "Hasarlı", sign: "-" },
   { value: "LOST", label: "Kayıp", sign: "-" },
] as const;

const schema = z
   .object({
      warehouseId: z.string().min(1, "Depo seçin"),
      delta: z
         .string()
         .regex(/^[+-]?\d{1,7}$/, "Tam sayı girin (örn. 10 veya -3)")
         .refine((v) => Number(v) !== 0, "Miktar 0 olamaz"),
      reason: z.enum([
         "INITIAL_STOCK",
         "RECEIVED",
         "FOUND",
         "CORRECTION",
         "DAMAGED",
         "LOST",
      ]),
      note: z.string().max(500, "En fazla 500 karakter"),
   })
   .superRefine((v, ctx) => {
      // Yalnızca arayüz koruması: yanlış işaretli girişi (örn. "Hasarlı" için +5) erken yakalar.
      const delta = Number(v.delta);
      if (!Number.isFinite(delta) || delta === 0) return;
      const sign = REASONS.find((r) => r.value === v.reason)?.sign;
      if (sign === "+" && delta < 0) {
         ctx.addIssue({
            code: "custom",
            path: ["delta"],
            message: "Bu neden için miktar pozitif olmalı",
         });
      }
      if (sign === "-" && delta > 0) {
         ctx.addIssue({
            code: "custom",
            path: ["delta"],
            message: "Bu neden için miktar negatif olmalı (örn. -3)",
         });
      }
   });
type FormValues = z.infer<typeof schema>;

export function StockPanel({ variant }: { variant: Variant }) {
   const queryClient = useQueryClient();
   const [result, setResult] = useState<string | null>(null);
   const [formError, setFormError] = useState<string | null>(null);

   const levels = useQuery({
      queryKey: ["stock", variant.id],
      queryFn: () =>
         api<StockLevel[]>(`/inventory/stock?variantId=${variant.id}`),
   });
   const warehouses = useQuery({
      queryKey: ["warehouses"],
      queryFn: () => api<Warehouse[]>("/inventory/warehouses"),
   });
   const activeWarehouses = (warehouses.data ?? []).filter((w) => w.active);

   const {
      register,
      handleSubmit,
      reset,
      setError,
      formState: { errors },
   } = useForm<FormValues>({
      resolver: zodResolver(schema),
      defaultValues: {
         warehouseId: "",
         delta: "",
         reason: "RECEIVED",
         note: "",
      },
   });

   const mutation = useMutation({
      mutationFn: (v: FormValues) =>
         api<StockAdjustmentResult>("/inventory/adjustments", {
            method: "POST",
            body: {
               variantId: variant.id,
               warehouseId: v.warehouseId,
               delta: Number(v.delta),
               reason: v.reason,
               note: v.note.trim() || null,
            },
         }),
      onSuccess: (res, v) => {
         queryClient.invalidateQueries({ queryKey: ["stock", variant.id] });
         setResult(
            `Kaydedildi. Eldeki stok: ${res.onHand}, kullanılabilir: ${res.available}.`,
         );
         // Depo ve nedeni koru (art arda giriş kolaylığı), miktar ve notu temizle.
         reset({
            warehouseId: v.warehouseId,
            delta: "",
            reason: v.reason,
            note: "",
         });
      },
      onError: (e) => {
         if (!(e instanceof ApiError))
            return setFormError("Bağlantı hatası. Lütfen tekrar deneyin.");
         if (
            e.code === "INSUFFICIENT_STOCK" ||
            e.code === "REASON_SIGN_MISMATCH"
         ) {
            return setError("delta", { message: e.message });
         }
         setFormError(e.message);
      },
   });

   return (
      <div className="space-y-6">
         <section aria-label="Depo bazlı stok" className="space-y-2">
            {levels.isPending ? (
               <p className="text-sm text-muted-foreground">Yükleniyor...</p>
            ) : levels.error ? (
               <p role="alert" className="text-sm text-destructive">
                  Stok bilgisi yüklenemedi.
               </p>
            ) : levels.data.length === 0 ? (
               <p className="text-sm text-muted-foreground">
                  Bu varyant için henüz stok kaydı yok.
               </p>
            ) : (
               <Table>
                  <TableHeader>
                     <TableRow>
                        <TableHead>Depo</TableHead>
                        <TableHead className="text-right">Eldeki</TableHead>
                        <TableHead className="text-right">Rezerve</TableHead>
                        <TableHead className="text-right">
                           Kullanılabilir
                        </TableHead>
                     </TableRow>
                  </TableHeader>
                  <TableBody>
                     {levels.data.map((l) => (
                        <TableRow key={l.warehouseId}>
                           <TableCell>
                              <span className="font-mono">
                                 {l.warehouseCode}
                              </span>{" "}
                              · {l.warehouseName}
                           </TableCell>
                           <TableCell className="text-right">
                              {l.onHand}
                           </TableCell>
                           <TableCell className="text-right">
                              {l.reserved}
                           </TableCell>
                           <TableCell className="text-right">
                              {l.available}
                           </TableCell>
                        </TableRow>
                     ))}
                  </TableBody>
               </Table>
            )}
         </section>

         <section
            aria-label="Stok düzeltme"
            className="space-y-3 border-t pt-4"
         >
            <h3 className="font-medium">Stok düzelt</h3>
            {warehouses.isPending ? null : activeWarehouses.length === 0 ? (
               <p className="text-sm text-muted-foreground">
                  Stok girebilmek için önce aktif bir depo oluşturun:{" "}
                  <Link href="/warehouses" className="underline">
                     Depolar
                  </Link>
               </p>
            ) : (
               <form
                  noValidate
                  className="space-y-4"
                  onChange={() => setResult(null)}
                  onSubmit={handleSubmit((v) => {
                     setFormError(null);
                     setResult(null);
                     mutation.mutate(v);
                  })}
               >
                  <div className="grid gap-4 sm:grid-cols-2">
                     <div className="space-y-2">
                        <Label htmlFor="s-warehouse">Depo</Label>
                        <select
                           id="s-warehouse"
                           className="h-9 w-full rounded-md border border-input bg-background px-3 text-sm"
                           aria-invalid={!!errors.warehouseId}
                           {...register("warehouseId")}
                        >
                           <option value="">Depo seçin</option>
                           {activeWarehouses.map((w) => (
                              <option key={w.id} value={w.id}>
                                 {w.code} · {w.name}
                              </option>
                           ))}
                        </select>
                        {errors.warehouseId && (
                           <p className="text-sm text-destructive">
                              {errors.warehouseId.message}
                           </p>
                        )}
                     </div>
                     <div className="space-y-2">
                        <Label htmlFor="s-reason">Neden</Label>
                        <select
                           id="s-reason"
                           className="h-9 w-full rounded-md border border-input bg-background px-3 text-sm"
                           {...register("reason")}
                        >
                           {REASONS.map((r) => (
                              <option key={r.value} value={r.value}>
                                 {r.label}
                              </option>
                           ))}
                        </select>
                     </div>
                     <div className="space-y-2">
                        <Label htmlFor="s-delta">
                           Miktar (+ ekler, - düşer)
                        </Label>
                        <Input
                           id="s-delta"
                           inputMode="numeric"
                           placeholder="10 veya -3"
                           aria-invalid={!!errors.delta}
                           {...register("delta")}
                        />
                        {errors.delta && (
                           <p className="text-sm text-destructive">
                              {errors.delta.message}
                           </p>
                        )}
                     </div>
                     <div className="space-y-2">
                        <Label htmlFor="s-note">Not (isteğe bağlı)</Label>
                        <Input
                           id="s-note"
                           aria-invalid={!!errors.note}
                           {...register("note")}
                        />
                        {errors.note && (
                           <p className="text-sm text-destructive">
                              {errors.note.message}
                           </p>
                        )}
                     </div>
                  </div>
                  {formError && (
                     <p role="alert" className="text-sm text-destructive">
                        {formError}
                     </p>
                  )}
                  {result && (
                     <p role="status" className="text-sm text-muted-foreground">
                        {result}
                     </p>
                  )}
                  <Button type="submit" disabled={mutation.isPending}>
                     {mutation.isPending ? "Kaydediliyor..." : "Stoğu kaydet"}
                  </Button>
               </form>
            )}
         </section>
      </div>
   );
}

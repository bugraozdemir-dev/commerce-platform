"use client";

import { useState } from "react";
import { useForm, useWatch } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { z } from "zod";
import { api, ApiError } from "@/lib/api";
import { fromLocalInput, toLocalInput } from "@/lib/format";
import { minorToLiraInput, parseLiraToMinor } from "@/lib/money";
import type { CustomerGroup, Promotion, PromotionTarget } from "@/lib/types";
import { FormField } from "@/components/form-field";
import { TargetEditor } from "@/components/promotions/target-editor";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";

const optionalMoney = (max: number, allowZero: boolean) =>
   z.string().refine((v) => {
      if (v.trim() === "") return true;
      const m = parseLiraToMinor(v);
      return m !== null && m <= max && (allowZero || m > 0);
   }, "Geçerli tutar girin ya da boş bırakın");

const optionalInt = (min: number, max: number) =>
   z
      .string()
      .refine(
         (v) =>
            v.trim() === "" ||
            (/^\d{1,9}$/.test(v.trim()) &&
               Number(v) >= min &&
               Number(v) <= max),
         `${min}-${max} arası tam sayı ya da boş`,
      );

// Kurallar backend'dekiyle aynı (PromotionRequest). Asıl doğrulama yine backend'de.
const schema = z
   .object({
      name: z
         .string()
         .trim()
         .min(1, "Ad gerekli")
         .max(200, "En fazla 200 karakter"),
      description: z.string().max(1000, "En fazla 1000 karakter"),
      couponCode: z
         .string()
         .refine(
            (v) => v.trim() === "" || /^[A-Za-z0-9_-]{3,30}$/.test(v.trim()),
            "3-30 karakter; harf, rakam, _ ve -",
         ),
      active: z.boolean(),
      startsAt: z.string(),
      endsAt: z.string(),
      priority: z
         .string()
         .refine(
            (v) => /^\d{1,4}$/.test(v.trim()) && Number(v) <= 1000,
            "0-1000 arası",
         ),
      stackable: z.boolean(),
      effectType: z.enum(["PERCENT", "AMOUNT"]),
      percent: z.string(),
      amount: z.string(),
      maxDiscount: optionalMoney(1_000_000_000, false),
      minSubtotal: optionalMoney(1_000_000_000, true),
      usageLimitTotal: optionalInt(1, 100_000_000),
      usageLimitPerCustomer: optionalInt(1, 100_000),
   })
   .superRefine((v, ctx) => {
      if (v.effectType === "PERCENT") {
         const ok = /^\d{1,3}([.,]\d{1,2})?$/.test(v.percent.trim());
         const n = Number(v.percent.trim().replace(",", "."));
         if (!ok || n < 0.01 || n > 100)
            ctx.addIssue({
               code: "custom",
               path: ["percent"],
               message: "0,01 ile 100 arası (en çok 2 ondalık)",
            });
      } else {
         const m = parseLiraToMinor(v.amount);
         if (m === null || m <= 0 || m > 1_000_000_000)
            ctx.addIssue({
               code: "custom",
               path: ["amount"],
               message: "Geçerli tutar girin (örn. 50)",
            });
      }
      if (
         v.startsAt &&
         v.endsAt &&
         new Date(v.endsAt) <= new Date(v.startsAt)
      ) {
         ctx.addIssue({
            code: "custom",
            path: ["endsAt"],
            message: "Bitiş, başlangıçtan sonra olmalı",
         });
      }
   });
type FormValues = z.infer<typeof schema>;

const serverFieldMap: Record<string, keyof FormValues> = {
   name: "name",
   description: "description",
   couponCode: "couponCode",
   priority: "priority",
   percent: "percent",
   amountMinor: "amount",
   maxDiscountMinor: "maxDiscount",
   minSubtotalMinor: "minSubtotal",
   usageLimitTotal: "usageLimitTotal",
   usageLimitPerCustomer: "usageLimitPerCustomer",
};

const orNull = (v: string) => (v.trim() === "" ? null : Number(v));
const moneyOrNull = (v: string) =>
   v.trim() === "" ? null : parseLiraToMinor(v);

export function PromotionForm({
   promotion,
   onDone,
}: {
   promotion?: Promotion;
   onDone: () => void;
}) {
   const queryClient = useQueryClient();
   const [formError, setFormError] = useState<string | null>(null);
   const [groupCodes, setGroupCodes] = useState<string[]>(
      promotion?.groupCodes ?? [],
   );
   const [targets, setTargets] = useState<PromotionTarget[]>(
      promotion?.targets ?? [],
   );

   const groups = useQuery({
      queryKey: ["customer-groups"],
      queryFn: () => api<CustomerGroup[]>("/customer-groups"),
   });

   const {
      register,
      control,
      handleSubmit,
      setError,
      formState: { errors },
   } = useForm<FormValues>({
      resolver: zodResolver(schema),
      defaultValues: {
         name: promotion?.name ?? "",
         description: promotion?.description ?? "",
         couponCode: promotion?.couponCode ?? "",
         active: promotion?.active ?? true,
         startsAt: toLocalInput(promotion?.startsAt ?? null),
         endsAt: toLocalInput(promotion?.endsAt ?? null),
         priority: String(promotion?.priority ?? 0),
         stackable: promotion?.stackable ?? false,
         effectType: promotion?.effectType ?? "PERCENT",
         percent:
            promotion?.percent != null
               ? String(promotion.percent).replace(".", ",")
               : "",
         amount:
            promotion?.amountMinor != null
               ? minorToLiraInput(promotion.amountMinor)
               : "",
         maxDiscount:
            promotion?.maxDiscountMinor != null
               ? minorToLiraInput(promotion.maxDiscountMinor)
               : "",
         minSubtotal:
            promotion?.minSubtotalMinor != null
               ? minorToLiraInput(promotion.minSubtotalMinor)
               : "",
         usageLimitTotal:
            promotion?.usageLimitTotal != null
               ? String(promotion.usageLimitTotal)
               : "",
         usageLimitPerCustomer:
            promotion?.usageLimitPerCustomer != null
               ? String(promotion.usageLimitPerCustomer)
               : "",
      },
   });
   const effectType = useWatch({ control, name: "effectType" });

   const mutation = useMutation({
      mutationFn: (v: FormValues) => {
         const body = {
            name: v.name.trim(),
            description: v.description.trim() || null,
            couponCode: promotion
               ? promotion.couponCode
               : v.couponCode.trim() || null, // kod değişmez; güncellemede mevcut kod gönderilir
            active: v.active,
            startsAt: fromLocalInput(v.startsAt),
            endsAt: fromLocalInput(v.endsAt),
            priority: Number(v.priority),
            stackable: v.stackable,
            effectType: v.effectType,
            percent:
               v.effectType === "PERCENT"
                  ? Number(v.percent.trim().replace(",", "."))
                  : null,
            amountMinor:
               v.effectType === "AMOUNT" ? parseLiraToMinor(v.amount) : null,
            maxDiscountMinor: moneyOrNull(v.maxDiscount),
            minSubtotalMinor: moneyOrNull(v.minSubtotal),
            usageLimitTotal: orNull(v.usageLimitTotal),
            usageLimitPerCustomer: orNull(v.usageLimitPerCustomer),
            groupCodes,
            targets: targets.map((t) => ({ type: t.type, id: t.id })),
         };
         return promotion
            ? api<Promotion>(`/promotions/${promotion.id}`, {
                 method: "PUT",
                 body,
              })
            : api<Promotion>("/promotions", { method: "POST", body });
      },
      onSuccess: () => {
         queryClient.invalidateQueries({ queryKey: ["promotions"] });
         onDone();
      },
      onError: (e) => {
         if (!(e instanceof ApiError))
            return setFormError("Bağlantı hatası. Lütfen tekrar deneyin.");
         if (e.code === "COUPON_CODE_TAKEN")
            return setError("couponCode", { message: e.message });
         if (e.code === "INVALID_WINDOW")
            return setError("endsAt", { message: e.message });
         if (e.code === "VALIDATION_ERROR" && e.fieldErrors) {
            let matched = false;
            for (const [field, message] of Object.entries(e.fieldErrors)) {
               const target = serverFieldMap[field];
               if (target) {
                  setError(target, { message });
                  matched = true;
               }
            }
            if (!matched) setFormError(Object.values(e.fieldErrors).join(" "));
            return;
         }
         setFormError(e.message);
      },
   });

   const toggleGroup = (code: string, on: boolean) =>
      setGroupCodes((cur) =>
         on ? [...cur, code] : cur.filter((c) => c !== code),
      );
   const visibleGroups = (groups.data ?? []).filter(
      (g) => g.active || groupCodes.includes(g.code),
   );

   return (
      <form
         noValidate
         className="space-y-5"
         onSubmit={handleSubmit((v) => {
            setFormError(null);
            mutation.mutate(v);
         })}
      >
         <div className="grid gap-4 sm:grid-cols-2">
            <FormField id="p-name" label="Ad" error={errors.name?.message}>
               <Input
                  id="p-name"
                  aria-invalid={!!errors.name}
                  {...register("name")}
               />
            </FormField>
            <FormField
               id="p-coupon"
               label="Kupon kodu (boşsa otomatik kampanya)"
               error={errors.couponCode?.message}
               hint={
                  promotion
                     ? "Kupon kodu oluşturulduktan sonra değiştirilemez."
                     : "Büyük/küçük harf fark etmez; müşteri kodu yazarak kullanır."
               }
            >
               <Input
                  id="p-coupon"
                  className="font-mono uppercase"
                  readOnly={!!promotion}
                  aria-invalid={!!errors.couponCode}
                  {...register("couponCode")}
               />
            </FormField>
         </div>
         <FormField
            id="p-desc"
            label="Açıklama (iç not, isteğe bağlı)"
            error={errors.description?.message}
         >
            <Input
               id="p-desc"
               aria-invalid={!!errors.description}
               {...register("description")}
            />
         </FormField>

         <fieldset className="space-y-3 rounded-md border p-3">
            <legend className="px-1 text-sm font-medium">İndirim</legend>
            <div className="grid gap-4 sm:grid-cols-2">
               <FormField id="p-effect" label="Tür">
                  <select
                     id="p-effect"
                     className="h-9 w-full rounded-md border border-input bg-background px-3 text-sm"
                     {...register("effectType")}
                  >
                     <option value="PERCENT">Yüzde indirimi</option>
                     <option value="AMOUNT">Tutar indirimi (TL)</option>
                  </select>
               </FormField>
               {effectType === "PERCENT" ? (
                  <FormField
                     id="p-percent"
                     label="Yüzde (%)"
                     error={errors.percent?.message}
                     hint="Kalem başına aşağı yuvarlanır."
                  >
                     <Input
                        id="p-percent"
                        inputMode="decimal"
                        placeholder="20"
                        aria-invalid={!!errors.percent}
                        {...register("percent")}
                     />
                  </FormField>
               ) : (
                  <FormField
                     id="p-amount"
                     label="Tutar (TL, KDV dahil)"
                     error={errors.amount?.message}
                     hint="Uygun kalemlere orantılı dağıtılır."
                  >
                     <Input
                        id="p-amount"
                        inputMode="decimal"
                        placeholder="50"
                        aria-invalid={!!errors.amount}
                        {...register("amount")}
                     />
                  </FormField>
               )}
               <FormField
                  id="p-max"
                  label="Azami indirim (TL, isteğe bağlı)"
                  error={errors.maxDiscount?.message}
               >
                  <Input
                     id="p-max"
                     inputMode="decimal"
                     aria-invalid={!!errors.maxDiscount}
                     {...register("maxDiscount")}
                  />
               </FormField>
               <FormField
                  id="p-min"
                  label="Asgari tutar (TL, isteğe bağlı)"
                  error={errors.minSubtotal?.message}
                  hint="Uygun kalemlerin toplamı bu tutarın altındaysa uygulanmaz."
               >
                  <Input
                     id="p-min"
                     inputMode="decimal"
                     aria-invalid={!!errors.minSubtotal}
                     {...register("minSubtotal")}
                  />
               </FormField>
            </div>
            <p className="text-xs text-muted-foreground">
               Sepette en çok indirim sağlayan birleşemeyen kampanya uygulanır;
               &quot;birleşebilir&quot; kampanyalar onun üstüne, kalan tutardan
               eklenir. Bir siparişte toplam indirim sepet tutarının
               %70&apos;ini aşamaz.
            </p>
         </fieldset>

         <fieldset className="space-y-3 rounded-md border p-3">
            <legend className="px-1 text-sm font-medium">
               Zaman ve öncelik
            </legend>
            <div className="grid gap-4 sm:grid-cols-2">
               <FormField
                  id="p-start"
                  label="Başlangıç (isteğe bağlı)"
                  error={errors.startsAt?.message}
               >
                  <Input
                     id="p-start"
                     type="datetime-local"
                     {...register("startsAt")}
                  />
               </FormField>
               <FormField
                  id="p-end"
                  label="Bitiş (isteğe bağlı)"
                  error={errors.endsAt?.message}
               >
                  <Input
                     id="p-end"
                     type="datetime-local"
                     aria-invalid={!!errors.endsAt}
                     {...register("endsAt")}
                  />
               </FormField>
               <FormField
                  id="p-priority"
                  label="Öncelik"
                  error={errors.priority?.message}
                  hint="Eşit indirimde yüksek öncelik kazanır; birleşenlerde sırayı belirler."
               >
                  <Input
                     id="p-priority"
                     inputMode="numeric"
                     aria-invalid={!!errors.priority}
                     {...register("priority")}
                  />
               </FormField>
            </div>
            <div className="flex items-center gap-2">
               <input
                  id="p-stackable"
                  type="checkbox"
                  className="size-4"
                  {...register("stackable")}
               />
               <Label htmlFor="p-stackable">
                  Birleşebilir (başka kampanyanın üstüne eklenebilir)
               </Label>
            </div>
            <div className="flex items-center gap-2">
               <input
                  id="p-active"
                  type="checkbox"
                  className="size-4"
                  {...register("active")}
               />
               <Label htmlFor="p-active">
                  Aktif (pasife almak kampanyayı hemen durdurur; mevcut
                  siparişler etkilenmez)
               </Label>
            </div>
         </fieldset>

         <fieldset className="space-y-3 rounded-md border p-3">
            <legend className="px-1 text-sm font-medium">
               Kullanım limitleri
            </legend>
            <div className="grid gap-4 sm:grid-cols-2">
               <FormField
                  id="p-total"
                  label="Toplam kullanım (isteğe bağlı)"
                  error={errors.usageLimitTotal?.message}
                  hint="İptal edilen siparişin kullanımı geri döner."
               >
                  <Input
                     id="p-total"
                     inputMode="numeric"
                     aria-invalid={!!errors.usageLimitTotal}
                     {...register("usageLimitTotal")}
                  />
               </FormField>
               <FormField
                  id="p-per"
                  label="Müşteri başına (isteğe bağlı)"
                  error={errors.usageLimitPerCustomer?.message}
                  hint="Girilirse giriş yapmayan müşteri kullanamaz."
               >
                  <Input
                     id="p-per"
                     inputMode="numeric"
                     aria-invalid={!!errors.usageLimitPerCustomer}
                     {...register("usageLimitPerCustomer")}
                  />
               </FormField>
            </div>
         </fieldset>

         <fieldset className="space-y-3 rounded-md border p-3">
            <legend className="px-1 text-sm font-medium">Hedef kitle</legend>
            {groups.isPending ? (
               <p className="text-sm text-muted-foreground">
                  Gruplar yükleniyor...
               </p>
            ) : groups.isError ? (
               <p role="alert" className="text-sm text-destructive">
                  Müşteri grupları yüklenemedi; seçili gruplar korunur.
               </p>
            ) : visibleGroups.length === 0 ? (
               <p className="text-sm text-muted-foreground">
                  Tanımlı müşteri grubu yok: kampanya herkese uygulanır.
               </p>
            ) : (
               <div className="space-y-2">
                  {visibleGroups.map((g) => (
                     <div key={g.code} className="flex items-center gap-2">
                        <input
                           id={`g-${g.code}`}
                           type="checkbox"
                           className="size-4"
                           checked={groupCodes.includes(g.code)}
                           onChange={(e) =>
                              toggleGroup(g.code, e.target.checked)
                           }
                        />
                        <Label htmlFor={`g-${g.code}`}>
                           {g.name}{" "}
                           <span className="font-mono text-xs text-muted-foreground">
                              {g.code}
                           </span>
                           {!g.active && " (pasif grup)"}
                        </Label>
                     </div>
                  ))}
               </div>
            )}
            <p className="text-xs text-muted-foreground">
               Hiç grup seçilmezse herkese uygulanır. Grup seçilirse yalnızca
               onaylı, süresi dolmamış üyeler yararlanır ve giriş yapmak
               gerekir.
            </p>
         </fieldset>

         <fieldset className="space-y-3 rounded-md border p-3">
            <legend className="px-1 text-sm font-medium">Hedef ürünler</legend>
            <TargetEditor value={targets} onChange={setTargets} />
         </fieldset>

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

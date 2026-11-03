"use client";

import { useState } from "react";
import { useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { z } from "zod";
import { api, ApiError } from "@/lib/api";
import type { CustomerGroup } from "@/lib/types";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";

// Kurallar backend'dekiyle aynı (GroupRequest). Asıl doğrulama yine backend'de.
const schema = z.object({
   code: z
      .string()
      .regex(/^[A-Z0-9_]{2,30}$/, "2-30 karakter; büyük harf, rakam ve _"),
   name: z
      .string()
      .trim()
      .min(1, "Ad gerekli")
      .max(100, "En fazla 100 karakter"),
   description: z.string().max(500, "En fazla 500 karakter"),
   validityDays: z
      .string()
      .refine(
         (v) =>
            /^\d{1,4}$/.test(v.trim()) && Number(v) >= 1 && Number(v) <= 3650,
         "1-3650 arası tam sayı",
      ),
   active: z.boolean(),
});
type FormValues = z.infer<typeof schema>;

export function GroupForm({
   group,
   onDone,
}: {
   group?: CustomerGroup;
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
         code: group?.code ?? "",
         name: group?.name ?? "",
         description: group?.description ?? "",
         validityDays: String(group?.validityDays ?? 365),
         active: group?.active ?? true,
      },
   });

   const mutation = useMutation({
      mutationFn: (v: FormValues) => {
         const body = {
            // Backend güncellemede de kodu ister ama değiştirmez; mevcut kodu aynen gönderiyoruz.
            code: group?.code ?? v.code,
            name: v.name.trim(),
            description: v.description.trim() || null,
            validityDays: Number(v.validityDays),
            active: v.active,
         };
         return group
            ? api<CustomerGroup>(`/customer-groups/${group.id}`, {
                 method: "PUT",
                 body,
              })
            : api<CustomerGroup>("/customer-groups", { method: "POST", body });
      },
      onSuccess: () => {
         queryClient.invalidateQueries({ queryKey: ["customer-groups"] });
         onDone();
      },
      onError: (e) => {
         if (!(e instanceof ApiError))
            return setFormError("Bağlantı hatası. Lütfen tekrar deneyin.");
         if (e.code === "GROUP_CODE_TAKEN")
            return setError("code", { message: e.message });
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
            <Label htmlFor="g-code">Kod</Label>
            <Input
               id="g-code"
               className="font-mono uppercase"
               readOnly={!!group}
               aria-invalid={!!errors.code}
               {...register("code", {
                  setValueAs: (v: string) => v.trim().toUpperCase(),
               })}
            />
            {group && (
               <p className="text-xs text-muted-foreground">
                  Kod oluşturulduktan sonra değiştirilemez.
               </p>
            )}
            {errors.code && (
               <p className="text-sm text-destructive">{errors.code.message}</p>
            )}
         </div>
         <div className="space-y-2">
            <Label htmlFor="g-name">Ad</Label>
            <Input
               id="g-name"
               aria-invalid={!!errors.name}
               {...register("name")}
            />
            {errors.name && (
               <p className="text-sm text-destructive">{errors.name.message}</p>
            )}
         </div>
         <div className="space-y-2">
            <Label htmlFor="g-desc">Açıklama (isteğe bağlı)</Label>
            <Input
               id="g-desc"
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
            <Label htmlFor="g-days">Üyelik süresi (gün)</Label>
            <Input
               id="g-days"
               inputMode="numeric"
               aria-invalid={!!errors.validityDays}
               {...register("validityDays")}
            />
            <p className="text-xs text-muted-foreground">
               Onay anından itibaren geçerlilik süresi. Değişiklik mevcut
               üyelikleri etkilemez, yeni onaylara uygulanır.
            </p>
            {errors.validityDays && (
               <p className="text-sm text-destructive">
                  {errors.validityDays.message}
               </p>
            )}
         </div>
         <div className="space-y-1">
            <div className="flex items-center gap-2">
               <input
                  id="g-active"
                  type="checkbox"
                  className="size-4"
                  {...register("active")}
               />
               <Label htmlFor="g-active">Aktif</Label>
            </div>
            <p className="text-xs text-muted-foreground">
               Pasif grupta yeni başvuru alınmaz ve mevcut üyelerin grup
               avantajı durur.
            </p>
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

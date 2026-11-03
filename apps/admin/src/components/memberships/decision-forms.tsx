"use client";

import { useState } from "react";
import { useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { z } from "zod";
import { api, ApiError } from "@/lib/api";
import type { ReviewItem } from "@/lib/types";
import { Button } from "@/components/ui/button";
import { Label } from "@/components/ui/label";

function useDecisionErrors(setMessage: (m: string) => void) {
   const queryClient = useQueryClient();
   return (e: unknown) => {
      if (!(e instanceof ApiError))
         return setMessage("Bağlantı hatası. Lütfen tekrar deneyin.");
      setMessage(e.message);
      // Başka bir yönetici önce davranmış olabilir: listeyi tazele ki güncel durum görünsün.
      if (e.code === "NOT_PENDING" || e.code === "NOT_APPROVED") {
         queryClient.invalidateQueries({ queryKey: ["memberships"] });
      }
   };
}

export function ApproveConfirm({
   item,
   onDone,
}: {
   item: ReviewItem;
   onDone: () => void;
}) {
   const queryClient = useQueryClient();
   const [error, setError] = useState<string | null>(null);
   const onError = useDecisionErrors(setError);

   const mutation = useMutation({
      mutationFn: () =>
         api(`/group-memberships/${item.id}/approve`, { method: "POST" }),
      onSuccess: () => {
         queryClient.invalidateQueries({ queryKey: ["memberships"] });
         onDone();
      },
      onError,
   });

   return (
      <div className="space-y-4">
         <p className="text-sm">
            <strong>{item.customerName}</strong> ({item.customerEmail})
            kişisinin <strong>{item.groupName}</strong> başvurusunu onaylamak
            üzeresiniz.
         </p>
         <p className="rounded-md border p-3 text-sm text-muted-foreground">
            Onaydan sonra başvuru belgesi sistemden silinir ve bir daha
            görüntülenemez. Belgeyi incelediğinizden emin olun. Müşteriye
            bilgilendirme e-postası gönderilir.
         </p>
         {error && (
            <p role="alert" className="text-sm text-destructive">
               {error}
            </p>
         )}
         <div className="flex justify-end gap-2">
            <Button type="button" variant="outline" onClick={onDone}>
               Vazgeç
            </Button>
            <Button
               type="button"
               disabled={mutation.isPending}
               onClick={() => mutation.mutate()}
            >
               {mutation.isPending ? "Onaylanıyor..." : "Onayla"}
            </Button>
         </div>
      </div>
   );
}

const reasonSchema = z.object({
   reason: z
      .string()
      .trim()
      .min(1, "Gerekçe gerekli")
      .max(500, "En fazla 500 karakter"),
});
type ReasonValues = z.infer<typeof reasonSchema>;

export function ReasonForm({
   item,
   action,
   onDone,
}: {
   item: ReviewItem;
   action: "reject" | "revoke";
   onDone: () => void;
}) {
   const queryClient = useQueryClient();
   const [formError, setFormError] = useState<string | null>(null);
   const onError = useDecisionErrors(setFormError);
   const {
      register,
      handleSubmit,
      formState: { errors },
   } = useForm<ReasonValues>({
      resolver: zodResolver(reasonSchema),
      defaultValues: { reason: "" },
   });

   const mutation = useMutation({
      mutationFn: (v: ReasonValues) =>
         api(`/group-memberships/${item.id}/${action}`, {
            method: "POST",
            body: { reason: v.reason.trim() },
         }),
      onSuccess: () => {
         queryClient.invalidateQueries({ queryKey: ["memberships"] });
         onDone();
      },
      onError,
   });

   const rejecting = action === "reject";

   return (
      <form
         noValidate
         className="space-y-4"
         onSubmit={handleSubmit((v) => {
            setFormError(null);
            mutation.mutate(v);
         })}
      >
         <p className="text-sm">
            <strong>{item.customerName}</strong> ({item.customerEmail}) ·{" "}
            {item.groupName}
         </p>
         <div className="space-y-2">
            <Label htmlFor="reason">Gerekçe</Label>
            <textarea
               id="reason"
               rows={4}
               className="w-full rounded-md border border-input bg-background px-3 py-2 text-sm"
               aria-invalid={!!errors.reason}
               {...register("reason")}
            />
            <p className="text-xs text-muted-foreground">
               Gerekçe müşteriye e-postayla iletilir; kişisel yorum ya da iç
               notlar yazmayın.
               {rejecting && " Başvuru belgesi sistemden silinir."}
            </p>
            {errors.reason && (
               <p className="text-sm text-destructive">
                  {errors.reason.message}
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
            <Button
               type="submit"
               variant="destructive"
               disabled={mutation.isPending}
            >
               {mutation.isPending
                  ? "Kaydediliyor..."
                  : rejecting
                    ? "Reddet"
                    : "Üyeliği iptal et"}
            </Button>
         </div>
      </form>
   );
}

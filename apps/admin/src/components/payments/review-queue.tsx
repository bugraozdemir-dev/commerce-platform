"use client";

import { useState } from "react";
import Link from "next/link";
import {
   keepPreviousData,
   useMutation,
   useQuery,
   useQueryClient,
} from "@tanstack/react-query";
import { api, ApiError } from "@/lib/api";
import { formatDateTime } from "@/lib/format";
import {
   label,
   paymentStatusLabels,
   refundReasonLabels,
   remainderRefundReasons,
   reviewReasonLabels,
} from "@/lib/labels";
import { formatMinor } from "@/lib/money";
import type { PageResponse, Refund, ReviewPayment } from "@/lib/types";
import { QueryError } from "@/components/query-error";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import {
   Dialog,
   DialogContent,
   DialogDescription,
   DialogHeader,
   DialogTitle,
} from "@/components/ui/dialog";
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

const PAGE_SIZE = 20;

type DialogState =
   | { kind: "resolve"; payment: ReviewPayment }
   | { kind: "remainder"; payment: ReviewPayment }
   | null;

function ResolveForm({
   payment,
   onDone,
}: {
   payment: ReviewPayment;
   onDone: () => void;
}) {
   const queryClient = useQueryClient();
   const [note, setNote] = useState("");
   const [error, setError] = useState<string | null>(null);
   const mutation = useMutation({
      mutationFn: () =>
         api(`/payments/${payment.paymentId}/resolve-review`, {
            method: "POST",
            body: { note: note.trim() },
         }),
      onSuccess: () => {
         queryClient.invalidateQueries({ queryKey: ["payment-review"] });
         onDone();
      },
      onError: (e) =>
         setError(
            e instanceof ApiError
               ? e.message
               : "Bağlantı hatası. Lütfen tekrar deneyin.",
         ),
   });
   return (
      <div className="space-y-4">
         <p className="text-sm">
            <strong>{payment.orderNumber}</strong>:{" "}
            {label(reviewReasonLabels, payment.reviewReason)}. Sorunu inceleyip
            gerekli işlemi yaptıktan sonra kaydı kapatın. Bu işlem para hareketi
            yapmaz.
         </p>
         <div className="space-y-2">
            <Label htmlFor="resolve-note">Çözüm notu</Label>
            <Input
               id="resolve-note"
               maxLength={500}
               value={note}
               onChange={(e) => setNote(e.target.value)}
            />
         </div>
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
               disabled={mutation.isPending || note.trim() === ""}
               onClick={() => mutation.mutate()}
            >
               {mutation.isPending
                  ? "Kaydediliyor..."
                  : "Çözüldü olarak işaretle"}
            </Button>
         </div>
      </div>
   );
}

function RemainderForm({
   payment,
   onDone,
}: {
   payment: ReviewPayment;
   onDone: () => void;
}) {
   const queryClient = useQueryClient();
   const [key, setKey] = useState(() => crypto.randomUUID());
   const [reason, setReason] = useState("DUPLICATE_PAYMENT");
   const [note, setNote] = useState("");
   const [error, setError] = useState<string | null>(null);
   const [uncertain, setUncertain] = useState(false);
   const remaining = payment.amountMinor - payment.refundedMinor;

   const mutation = useMutation({
      mutationFn: () =>
         api<Refund>(`/payments/${payment.paymentId}/refund-remainder`, {
            method: "POST",
            headers: { "Idempotency-Key": key },
            body: { reason, note: note.trim() || null },
         }),
      onSuccess: (refund) => {
         queryClient.invalidateQueries({ queryKey: ["payment-review"] });
         queryClient.invalidateQueries({ queryKey: ["orders"] });
         if (refund.status === "INITIATED") {
            setUncertain(true);
            setError(null);
         } else if (refund.status === "FAILED") {
            setKey(crypto.randomUUID());
            setError(
               `Sağlayıcı iadeyi reddetti (${refund.failureCode ?? "bilinmeyen neden"}). İsterseniz yeniden deneyebilirsiniz.`,
            );
         } else {
            onDone();
         }
      },
      onError: (e) =>
         setError(
            e instanceof ApiError
               ? e.message
               : "Bağlantı hatası. Lütfen tekrar deneyin.",
         ),
   });
   const locked = uncertain || mutation.isPending;

   return (
      <div className="space-y-4">
         <p className="text-sm">
            <strong>{payment.orderNumber}</strong> için gelen{" "}
            {label(reviewReasonLabels, payment.reviewReason).toLowerCase()}{" "}
            ödemesinin kalan tutarı olan{" "}
            <strong>{formatMinor(remaining)}</strong> müşteriye iade edilecek.
         </p>
         <div className="grid gap-3 sm:grid-cols-2">
            <div className="space-y-2">
               <Label htmlFor="rem-reason">Neden</Label>
               <select
                  id="rem-reason"
                  className="h-9 w-full rounded-md border border-input bg-background px-3 text-sm"
                  value={reason}
                  disabled={locked}
                  onChange={(e) => setReason(e.target.value)}
               >
                  {Object.entries(refundReasonLabels).map(([value, text]) => (
                     <option key={value} value={value}>
                        {text}
                     </option>
                  ))}
               </select>
            </div>
            <div className="space-y-2">
               <Label htmlFor="rem-note">Not (isteğe bağlı)</Label>
               <Input
                  id="rem-note"
                  maxLength={500}
                  value={note}
                  disabled={locked}
                  onChange={(e) => setNote(e.target.value)}
               />
            </div>
         </div>
         {uncertain && (
            <p
               role="status"
               className="rounded-md border border-amber-500/50 p-3 text-sm"
            >
               Ödeme sağlayıcısından yanıt alınamadı; iade kaydedildi. Aynı
               isteği tekrar göndermek güvenlidir (ikinci iade oluşmaz).
            </p>
         )}
         {error && (
            <p role="alert" className="text-sm text-destructive">
               {error}
            </p>
         )}
         <div className="flex justify-end gap-2">
            <Button type="button" variant="outline" onClick={onDone}>
               Kapat
            </Button>
            <Button
               type="button"
               disabled={mutation.isPending || remaining <= 0}
               onClick={() => mutation.mutate()}
            >
               {mutation.isPending
                  ? "Gönderiliyor..."
                  : uncertain
                    ? "Aynı isteği tekrar dene"
                    : "Kalanı iade et"}
            </Button>
         </div>
      </div>
   );
}

export function ReviewQueue() {
   const [page, setPage] = useState(0);
   const [dialog, setDialog] = useState<DialogState>(null);
   const close = () => setDialog(null);

   const { data, isPending, isFetching, error } = useQuery({
      queryKey: ["payment-review", { page }],
      queryFn: () =>
         api<PageResponse<ReviewPayment>>(
            `/payments/review?page=${page}&size=${PAGE_SIZE}`,
         ),
      placeholderData: keepPreviousData,
   });

   if (error) return <QueryError error={error} what="İnceleme kuyruğu" />;
   if (isPending) return <p className="text-muted-foreground">Yükleniyor...</p>;

   return (
      <div className="space-y-4">
         {data.items.length === 0 ? (
            <div className="rounded-lg border border-dashed p-8 text-center text-muted-foreground">
               İnceleme bekleyen ödeme yok.
            </div>
         ) : (
            <div aria-busy={isFetching}>
               <Table>
                  <TableHeader>
                     <TableRow>
                        <TableHead>Sipariş</TableHead>
                        <TableHead>Neden</TableHead>
                        <TableHead>Ödeme</TableHead>
                        <TableHead className="text-right">Tutar</TableHead>
                        <TableHead>Tarih</TableHead>
                        <TableHead className="text-right">İşlem</TableHead>
                     </TableRow>
                  </TableHeader>
                  <TableBody>
                     {data.items.map((p) => (
                        <TableRow key={p.paymentId}>
                           <TableCell className="font-mono">
                              <Link
                                 href={`/orders/${p.orderNumber}`}
                                 className="hover:underline"
                              >
                                 {p.orderNumber}
                              </Link>
                           </TableCell>
                           <TableCell>
                              <Badge variant="destructive">
                                 {label(reviewReasonLabels, p.reviewReason)}
                              </Badge>
                           </TableCell>
                           <TableCell>
                              {label(paymentStatusLabels, p.status)}
                           </TableCell>
                           <TableCell className="text-right">
                              {formatMinor(p.amountMinor)}
                              {p.refundedMinor > 0 && (
                                 <div className="text-xs text-muted-foreground">
                                    İade: {formatMinor(p.refundedMinor)}
                                 </div>
                              )}
                           </TableCell>
                           <TableCell>{formatDateTime(p.createdAt)}</TableCell>
                           <TableCell className="space-x-2 text-right">
                              {remainderRefundReasons.includes(
                                 p.reviewReason,
                              ) &&
                                 p.amountMinor > p.refundedMinor && (
                                    <Button
                                       size="sm"
                                       variant="outline"
                                       onClick={() =>
                                          setDialog({
                                             kind: "remainder",
                                             payment: p,
                                          })
                                       }
                                    >
                                       Kalanı iade et
                                    </Button>
                                 )}
                              <Button
                                 size="sm"
                                 variant="outline"
                                 onClick={() =>
                                    setDialog({ kind: "resolve", payment: p })
                                 }
                              >
                                 Çözüldü
                              </Button>
                           </TableCell>
                        </TableRow>
                     ))}
                  </TableBody>
               </Table>
               <div className="mt-4 flex items-center justify-between text-sm">
                  <span className="text-muted-foreground">
                     Sayfa {data.page + 1} / {Math.max(data.totalPages, 1)} ·{" "}
                     {data.totalElements} kayıt
                  </span>
                  <div className="flex gap-2">
                     <Button
                        variant="outline"
                        size="sm"
                        disabled={page === 0}
                        onClick={() => setPage((p) => p - 1)}
                     >
                        Önceki
                     </Button>
                     <Button
                        variant="outline"
                        size="sm"
                        disabled={page + 1 >= data.totalPages}
                        onClick={() => setPage((p) => p + 1)}
                     >
                        Sonraki
                     </Button>
                  </div>
               </div>
            </div>
         )}

         <Dialog
            open={dialog !== null}
            onOpenChange={(open) => !open && close()}
         >
            <DialogContent>
               <DialogHeader>
                  <DialogTitle>
                     {dialog?.kind === "remainder"
                        ? "Kalan tutarı iade et"
                        : "İncelemeyi kapat"}
                  </DialogTitle>
                  <DialogDescription>
                     Bu işlem denetim kaydına yazılır.
                  </DialogDescription>
               </DialogHeader>
               {dialog?.kind === "resolve" && (
                  <ResolveForm
                     key={dialog.payment.paymentId}
                     payment={dialog.payment}
                     onDone={close}
                  />
               )}
               {dialog?.kind === "remainder" && (
                  <RemainderForm
                     key={dialog.payment.paymentId}
                     payment={dialog.payment}
                     onDone={close}
                  />
               )}
            </DialogContent>
         </Dialog>
      </div>
   );
}

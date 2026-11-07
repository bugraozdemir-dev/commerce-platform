"use client";

import { useState } from "react";
import Link from "next/link";
import { useQuery } from "@tanstack/react-query";
import { api, ApiError } from "@/lib/api";
import { formatDateTime } from "@/lib/format";
import {
   actorLabels,
   label,
   orderStatusLabels,
   orderStatusVariant,
   paymentStatusLabels,
   refundReasonLabels,
   refundStatusLabels,
   reviewReasonLabels,
} from "@/lib/labels";
import { formatMinor } from "@/lib/money";
import type {
   AdminOrderDetail,
   AdminPayment,
   PostalAddress,
   Refund,
} from "@/lib/types";
import { CancelForm } from "@/components/orders/cancel-form";
import { RefundForm } from "@/components/orders/refund-form";
import { RestockForm } from "@/components/orders/restock-form";
import { QueryError } from "@/components/query-error";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import {
   Dialog,
   DialogContent,
   DialogDescription,
   DialogHeader,
   DialogTitle,
} from "@/components/ui/dialog";
import {
   Table,
   TableBody,
   TableCell,
   TableHead,
   TableHeader,
   TableRow,
} from "@/components/ui/table";

type DialogState =
   | { kind: "refund" }
   | { kind: "cancel" }
   | { kind: "restock"; refund: Refund }
   | null;

function Address({ title, a }: { title: string; a: PostalAddress }) {
   return (
      <div className="text-sm">
         <div className="mb-1 font-medium">{title}</div>
         <div>{a.recipientName}</div>
         <div>{a.phone}</div>
         <div>
            {a.addressLine}
            {a.neighborhood ? `, ${a.neighborhood}` : ""}
         </div>
         <div>
            {a.district} / {a.province} {a.postalCode ?? ""}
         </div>
      </div>
   );
}

export function OrderDetail({ number }: { number: string }) {
   const [dialog, setDialog] = useState<DialogState>(null);
   const close = () => setDialog(null);

   const order = useQuery({
      queryKey: ["order", number],
      queryFn: () => api<AdminOrderDetail>(`/orders/${number}`),
   });
   const payments = useQuery({
      queryKey: ["order-payments", number],
      queryFn: () => api<AdminPayment[]>(`/orders/${number}/payments`),
   });
   const refunds = useQuery({
      queryKey: ["order-refunds", number],
      queryFn: () => api<Refund[]>(`/orders/${number}/refunds`),
   });

   if (order.isPending)
      return <p className="text-muted-foreground">Yükleniyor...</p>;
   if (order.error) {
      if (order.error instanceof ApiError && order.error.status === 404) {
         return (
            <p>
               Sipariş bulunamadı.{" "}
               <Link href="/orders" className="underline">
                  Listeye dön
               </Link>
            </p>
         );
      }
      return <QueryError error={order.error} what="Sipariş" />;
   }

   const o = order.data;
   // Ödeme ve iade bilgisini yalnızca Sahip ve Sipariş yöneticisi görür; destek rolünde bu bölümler 403 döner.
   const canManage = payments.isSuccess && refunds.isSuccess;
   const noPermission = [payments.error, refunds.error].some(
      (e) => e instanceof ApiError && e.status === 403,
   );

   const activeRefunds = (refunds.data ?? []).filter(
      (r) => r.status !== "FAILED",
   );
   const refundedQty = new Map<string, number>();
   activeRefunds.forEach((r) =>
      r.items.forEach((i) =>
         refundedQty.set(
            i.orderItemId,
            (refundedQty.get(i.orderItemId) ?? 0) + i.quantity,
         ),
      ),
   );
   const shippingRefunded = activeRefunds.some((r) => r.shippingMinor > 0);
   const refundedMinor = (payments.data ?? []).reduce(
      (s, p) => s + p.refundedMinor,
      0,
   );
   const hasPaid = (payments.data ?? []).some((p) =>
      [
         "SUCCEEDED",
         "REFUND_PENDING",
         "PARTIALLY_REFUNDED",
         "REFUNDED",
      ].includes(p.status),
   );
   const nameOf = (itemId: string) =>
      o.items.find((i) => i.id === itemId)?.productName ?? "Ürün";

   return (
      <div className="space-y-6">
         <div className="flex flex-wrap items-center justify-between gap-3">
            <div className="flex items-center gap-3">
               <h2 className="font-mono text-xl font-semibold">
                  {o.orderNumber}
               </h2>
               <Badge variant={orderStatusVariant(o.status)}>
                  {label(orderStatusLabels, o.status)}
               </Badge>
            </div>
            {canManage && (
               <div className="flex gap-2">
                  {hasPaid && o.status !== "PENDING_PAYMENT" && (
                     <Button
                        variant="outline"
                        onClick={() => setDialog({ kind: "refund" })}
                     >
                        Kalem iadesi
                     </Button>
                  )}
                  {o.status === "CONFIRMED" && hasPaid && (
                     <Button
                        variant="destructive"
                        onClick={() => setDialog({ kind: "cancel" })}
                     >
                        İptal et ve iade et
                     </Button>
                  )}
               </div>
            )}
         </div>

         <div className="grid gap-4 md:grid-cols-3">
            <Card>
               <CardHeader>
                  <CardTitle className="text-base">Sipariş</CardTitle>
               </CardHeader>
               <CardContent className="space-y-1 text-sm">
                  <div>Tarih: {formatDateTime(o.createdAt)}</div>
                  <div>E-posta: {o.contactEmail}</div>
                  <div>
                     {o.customerId ? "Üye siparişi" : "Misafir siparişi"}
                  </div>
                  {o.paymentDeadline && (
                     <div>Ödeme son: {formatDateTime(o.paymentDeadline)}</div>
                  )}
                  {o.cancelReason && <div>İptal nedeni: {o.cancelReason}</div>}
               </CardContent>
            </Card>
            <Card>
               <CardContent className="grid gap-4 pt-6">
                  <Address title="Teslimat adresi" a={o.shippingAddress} />
               </CardContent>
            </Card>
            <Card>
               <CardContent className="grid gap-4 pt-6">
                  <Address title="Fatura adresi" a={o.billingAddress} />
               </CardContent>
            </Card>
         </div>

         <section className="space-y-2">
            <h3 className="text-lg font-semibold">Kalemler</h3>
            <Table>
               <TableHeader>
                  <TableRow>
                     <TableHead>Ürün</TableHead>
                     <TableHead className="text-right">Adet</TableHead>
                     <TableHead className="text-right">Birim</TableHead>
                     <TableHead className="text-right">İndirim</TableHead>
                     <TableHead className="text-right">Toplam</TableHead>
                     <TableHead className="text-right">KDV</TableHead>
                     <TableHead className="text-right">İade edilen</TableHead>
                  </TableRow>
               </TableHeader>
               <TableBody>
                  {o.items.map((i) => (
                     <TableRow key={i.id}>
                        <TableCell>
                           <div className="font-medium">{i.productName}</div>
                           <div className="text-xs text-muted-foreground">
                              {i.variantName} ·{" "}
                              <span className="font-mono">{i.sku}</span>
                           </div>
                        </TableCell>
                        <TableCell className="text-right">
                           {i.quantity}
                        </TableCell>
                        <TableCell className="text-right">
                           {formatMinor(i.unitPriceMinor)}
                        </TableCell>
                        <TableCell className="text-right">
                           {i.discountMinor > 0
                              ? `-${formatMinor(i.discountMinor)}`
                              : "—"}
                        </TableCell>
                        <TableCell className="text-right">
                           {formatMinor(i.lineTotalMinor)}
                        </TableCell>
                        <TableCell className="text-right">
                           %{i.taxRatePercent} ({formatMinor(i.lineTaxMinor)})
                        </TableCell>
                        <TableCell className="text-right">
                           {refunds.isSuccess
                              ? `${refundedQty.get(i.id) ?? 0}/${i.quantity}`
                              : "—"}
                        </TableCell>
                     </TableRow>
                  ))}
               </TableBody>
            </Table>
            <div className="ml-auto max-w-sm space-y-1 text-sm">
               <div className="flex justify-between">
                  <span>Ara toplam</span>
                  <span>{formatMinor(o.totals.itemsSubtotalMinor)}</span>
               </div>
               {o.discounts.map((d) => (
                  <div
                     key={d.promotionId + d.name}
                     className="flex justify-between text-muted-foreground"
                  >
                     <span>
                        İndirim: {d.name}
                        {d.couponCode ? ` (${d.couponCode})` : ""}
                     </span>
                     <span>-{formatMinor(d.discountMinor)}</span>
                  </div>
               ))}
               <div className="flex justify-between">
                  <span>
                     Kargo ({o.shipping.name}, {o.shipping.carrierCode})
                  </span>
                  <span>{formatMinor(o.totals.shippingMinor)}</span>
               </div>
               <div className="flex justify-between border-t pt-1 font-semibold">
                  <span>Toplam (KDV dahil)</span>
                  <span>{formatMinor(o.totals.totalMinor)}</span>
               </div>
               <div className="flex justify-between text-xs text-muted-foreground">
                  <span>İçindeki KDV</span>
                  <span>{formatMinor(o.totals.taxIncludedMinor)}</span>
               </div>
            </div>
         </section>

         <section className="space-y-2">
            <h3 className="text-lg font-semibold">Ödemeler</h3>
            {payments.isPending ? (
               <p className="text-sm text-muted-foreground">Yükleniyor...</p>
            ) : noPermission ? (
               <p className="text-sm text-muted-foreground">
                  Ödeme ve iade bilgilerini yalnızca Sahip ve Sipariş yöneticisi
                  görebilir.
               </p>
            ) : payments.error ? (
               <QueryError error={payments.error} what="Ödemeler" />
            ) : payments.data.length === 0 ? (
               <p className="text-sm text-muted-foreground">
                  Henüz ödeme denemesi yok.
               </p>
            ) : (
               <Table>
                  <TableHeader>
                     <TableRow>
                        <TableHead>Tarih</TableHead>
                        <TableHead>Durum</TableHead>
                        <TableHead className="text-right">Tutar</TableHead>
                        <TableHead className="text-right">
                           İade edilen
                        </TableHead>
                        <TableHead>Sağlayıcı</TableHead>
                        <TableHead>İnceleme</TableHead>
                     </TableRow>
                  </TableHeader>
                  <TableBody>
                     {payments.data.map((p) => (
                        <TableRow key={p.id}>
                           <TableCell>{formatDateTime(p.createdAt)}</TableCell>
                           <TableCell>
                              {label(paymentStatusLabels, p.status)}
                              {p.failureCode && (
                                 <div className="text-xs text-muted-foreground">
                                    {p.failureCode}
                                 </div>
                              )}
                           </TableCell>
                           <TableCell className="text-right">
                              {formatMinor(p.amountMinor)}
                           </TableCell>
                           <TableCell className="text-right">
                              {formatMinor(p.refundedMinor)}
                              {p.refundPendingMinor > 0 && (
                                 <div className="text-xs text-muted-foreground">
                                    +{formatMinor(p.refundPendingMinor)}{" "}
                                    işleniyor
                                 </div>
                              )}
                           </TableCell>
                           <TableCell className="font-mono text-xs">
                              {p.provider}
                           </TableCell>
                           <TableCell>
                              {p.needsReview ? (
                                 <Badge variant="destructive">
                                    {label(reviewReasonLabels, p.reviewReason)}
                                 </Badge>
                              ) : (
                                 "—"
                              )}
                           </TableCell>
                        </TableRow>
                     ))}
                  </TableBody>
               </Table>
            )}
         </section>

         {refunds.isSuccess && (
            <section className="space-y-2">
               <h3 className="text-lg font-semibold">İadeler</h3>
               {refunds.data.length === 0 ? (
                  <p className="text-sm text-muted-foreground">
                     Henüz iade yok.
                  </p>
               ) : (
                  <div className="space-y-2">
                     {refunds.data.map((r) => (
                        <div
                           key={r.id}
                           className="rounded-md border p-3 text-sm"
                        >
                           <div className="flex flex-wrap items-center justify-between gap-2">
                              <div className="flex items-center gap-2">
                                 <Badge
                                    variant={
                                       r.status === "FAILED"
                                          ? "destructive"
                                          : r.status === "SUCCEEDED"
                                            ? "default"
                                            : "secondary"
                                    }
                                 >
                                    {label(refundStatusLabels, r.status)}
                                 </Badge>
                                 <strong>{formatMinor(r.amountMinor)}</strong>
                                 <span className="text-muted-foreground">
                                    {label(refundReasonLabels, r.reason)} ·{" "}
                                    {formatDateTime(r.createdAt)}
                                 </span>
                              </div>
                              {r.status === "SUCCEEDED" &&
                                 r.items.some(
                                    (i) => i.restockedQuantity < i.quantity,
                                 ) && (
                                    <Button
                                       variant="outline"
                                       size="sm"
                                       onClick={() =>
                                          setDialog({
                                             kind: "restock",
                                             refund: r,
                                          })
                                       }
                                    >
                                       Stoğa al
                                    </Button>
                                 )}
                           </div>
                           <ul className="mt-2 list-inside list-disc text-muted-foreground">
                              {r.items.map((i) => (
                                 <li key={i.orderItemId}>
                                    {nameOf(i.orderItemId)}: {i.quantity} adet (
                                    {formatMinor(i.amountMinor)})
                                    {i.restockedQuantity > 0 &&
                                       ` · stoğa alınan ${i.restockedQuantity}`}
                                 </li>
                              ))}
                              {r.shippingMinor > 0 && (
                                 <li>
                                    Kargo ücreti ({formatMinor(r.shippingMinor)}
                                    )
                                 </li>
                              )}
                              {r.kind === "REMAINDER" && (
                                 <li>Kalan tutar iadesi</li>
                              )}
                           </ul>
                           {r.failureCode && (
                              <p className="mt-1 text-xs text-destructive">
                                 Hata kodu: {r.failureCode}
                              </p>
                           )}
                           {r.note && (
                              <p className="mt-1 text-xs text-muted-foreground">
                                 Not: {r.note}
                              </p>
                           )}
                        </div>
                     ))}
                  </div>
               )}
            </section>
         )}

         <section className="space-y-2">
            <h3 className="text-lg font-semibold">Durum geçmişi</h3>
            <Table>
               <TableHeader>
                  <TableRow>
                     <TableHead>Zaman</TableHead>
                     <TableHead>Değişiklik</TableHead>
                     <TableHead>Neden</TableHead>
                     <TableHead>Kim</TableHead>
                  </TableRow>
               </TableHeader>
               <TableBody>
                  {o.history.map((h, idx) => (
                     <TableRow key={idx}>
                        <TableCell>{formatDateTime(h.createdAt)}</TableCell>
                        <TableCell>
                           {h.fromStatus
                              ? `${label(orderStatusLabels, h.fromStatus)} → `
                              : ""}
                           {label(orderStatusLabels, h.toStatus)}
                        </TableCell>
                        <TableCell className="font-mono text-xs">
                           {h.reason ?? "—"}
                        </TableCell>
                        <TableCell>{label(actorLabels, h.actorType)}</TableCell>
                     </TableRow>
                  ))}
               </TableBody>
            </Table>
            <p className="text-xs text-muted-foreground">
               Mesafeli satış onayı: sürüm{" "}
               {o.consent.distanceSalesVersion ?? "—"},{" "}
               {formatDateTime(o.consent.acceptedAt)}, IP {o.consent.ip ?? "—"}
            </p>
         </section>

         <Dialog
            open={dialog !== null}
            onOpenChange={(open) => !open && close()}
         >
            <DialogContent className="max-h-[90vh] overflow-y-auto sm:max-w-2xl">
               <DialogHeader>
                  <DialogTitle>
                     {dialog?.kind === "refund"
                        ? "Kalem iadesi"
                        : dialog?.kind === "cancel"
                          ? "Siparişi iptal et ve iade et"
                          : "İadeyi stoğa al"}
                  </DialogTitle>
                  <DialogDescription>{o.orderNumber}</DialogDescription>
               </DialogHeader>
               {dialog?.kind === "refund" && (
                  <RefundForm
                     order={o}
                     refundedQty={refundedQty}
                     shippingRefunded={shippingRefunded}
                     onDone={close}
                  />
               )}
               {dialog?.kind === "cancel" && (
                  <CancelForm
                     order={o}
                     refundedMinor={refundedMinor}
                     onDone={close}
                  />
               )}
               {dialog?.kind === "restock" && (
                  <RestockForm
                     key={dialog.refund.id}
                     order={o}
                     refund={dialog.refund}
                     onDone={close}
                  />
               )}
            </DialogContent>
         </Dialog>
      </div>
   );
}

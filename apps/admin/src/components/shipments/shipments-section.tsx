"use client";

import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api, ApiError } from "@/lib/api";
import { formatDateTime } from "@/lib/format";
import { label, shipBlockedLabels, shipmentStatusLabels } from "@/lib/labels";
import { invalidateOrder } from "@/lib/order-queries";
import type { AdminOrderDetail, Shippable, Shipment } from "@/lib/types";
import { ShipmentForm } from "@/components/shipments/shipment-form";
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

const statusVariant = (
  s: string,
): "default" | "secondary" | "destructive" | "outline" =>
  s === "CANCELLED"
    ? "destructive"
    : s === "DELIVERED"
      ? "default"
      : s === "REQUESTED"
        ? "outline"
        : "secondary";

export function ShipmentsSection({ order }: { order: AdminOrderDetail }) {
  const queryClient = useQueryClient();
  const number = order.orderNumber;
  const [open, setOpen] = useState(false);
  const [confirming, setConfirming] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);

  const shipments = useQuery({
    queryKey: ["order-shipments", number],
    queryFn: () => api<Shipment[]>(`/orders/${number}/shipments`),
  });
  const shippable = useQuery({
    queryKey: ["order-shippable", number],
    queryFn: () => api<Shippable>(`/orders/${number}/shippable`),
  });

  const cancel = useMutation({
    mutationFn: (id: string) =>
      api<Shipment>(`/shipments/${id}/cancel`, { method: "POST", body: {} }),
    onSuccess: () => {
      setConfirming(null);
      setError(null);
      invalidateOrder(queryClient, number);
    },
    onError: (e) =>
      setError(
        e instanceof ApiError
          ? e.message
          : "Bağlantı hatası. Lütfen tekrar deneyin.",
      ),
  });

  const nameOf = (itemId: string) =>
    order.items.find((i) => i.id === itemId)?.productName ?? "Ürün";

  if (shipments.isPending || shippable.isPending)
    return (
      <p className="text-sm text-muted-foreground">Gönderiler yükleniyor...</p>
    );
  if (shipments.error)
    return <QueryError error={shipments.error} what="Gönderiler" />;
  if (shippable.error)
    return (
      <QueryError error={shippable.error} what="Gönderilebilir miktarlar" />
    );

  const s = shippable.data;

  return (
    <section className="space-y-2">
      <div className="flex items-center justify-between">
        <h3 className="text-lg font-semibold">Gönderiler</h3>
        {s.canCreate && (
          <Button onClick={() => setOpen(true)}>Gönderi oluştur</Button>
        )}
      </div>
      {!s.canCreate && s.blockedReason && shipments.data.length === 0 && (
        <p className="text-sm text-muted-foreground">
          {label(shipBlockedLabels, s.blockedReason)}
        </p>
      )}
      {!s.canCreate && s.blockedReason === "SHIPMENT_IN_PROGRESS" && (
        <p className="text-sm text-amber-600">
          {label(shipBlockedLabels, s.blockedReason)}
        </p>
      )}
      {error && (
        <p role="alert" className="text-sm text-destructive">
          {error}
        </p>
      )}

      {shipments.data.length === 0 ? (
        s.canCreate && (
          <p className="text-sm text-muted-foreground">Henüz gönderi yok.</p>
        )
      ) : (
        <div className="space-y-2">
          {shipments.data.map((sh) => (
            <div key={sh.id} className="rounded-md border p-3 text-sm">
              <div className="flex flex-wrap items-center justify-between gap-2">
                <div className="flex flex-wrap items-center gap-2">
                  <Badge variant={statusVariant(sh.status)}>
                    {label(shipmentStatusLabels, sh.status)}
                  </Badge>
                  <span className="font-mono text-xs">{sh.carrierCode}</span>
                  {sh.trackingNumber && (
                    <span className="font-mono">{sh.trackingNumber}</span>
                  )}
                  <span className="text-muted-foreground">
                    {formatDateTime(sh.createdAt)}
                  </span>
                </div>
                <div className="flex items-center gap-2">
                  {sh.labelUrl && sh.status !== "CANCELLED" && (
                    <a
                      href={sh.labelUrl}
                      target="_blank"
                      rel="noopener noreferrer"
                      className="underline"
                    >
                      Etiket
                    </a>
                  )}
                  {(sh.status === "CREATED" || sh.status === "REQUESTED") &&
                    (confirming === sh.id ? (
                      <span className="flex items-center gap-1">
                        <Button
                          size="sm"
                          variant="destructive"
                          disabled={cancel.isPending}
                          onClick={() => cancel.mutate(sh.id)}
                        >
                          Evet, iptal et
                        </Button>
                        <Button
                          size="sm"
                          variant="outline"
                          onClick={() => setConfirming(null)}
                        >
                          Vazgeç
                        </Button>
                      </span>
                    ) : (
                      <Button
                        size="sm"
                        variant="outline"
                        onClick={() => setConfirming(sh.id)}
                      >
                        İptal et
                      </Button>
                    ))}
                </div>
              </div>
              {confirming === sh.id && sh.status === "REQUESTED" && (
                <p className="mt-2 text-xs text-amber-600">
                  Kargo firmasından yanıt alınamamıştı; gönderi firmada oluşmuş
                  olabilir. İptal etmeden önce firmanın panelinden kontrol edin.
                </p>
              )}
              <ul className="mt-2 list-inside list-disc text-muted-foreground">
                {sh.items.map((i) => (
                  <li key={i.orderItemId}>
                    {nameOf(i.orderItemId)}: {i.quantity} adet
                  </li>
                ))}
              </ul>
              {sh.failureCode && (
                <p className="mt-1 text-xs text-destructive">
                  Hata kodu: {sh.failureCode}
                </p>
              )}
              {sh.shippedAt && (
                <p className="mt-1 text-xs text-muted-foreground">
                  Kargoya verildi: {formatDateTime(sh.shippedAt)}
                </p>
              )}
              {sh.deliveredAt && (
                <p className="text-xs text-muted-foreground">
                  Teslim edildi: {formatDateTime(sh.deliveredAt)}
                </p>
              )}
            </div>
          ))}
        </div>
      )}

      <Dialog open={open} onOpenChange={setOpen}>
        <DialogContent className="max-h-[90vh] overflow-y-auto sm:max-w-2xl">
          <DialogHeader>
            <DialogTitle>Gönderi oluştur</DialogTitle>
            <DialogDescription>{number}</DialogDescription>
          </DialogHeader>
          {open && (
            <ShipmentForm
              orderNumber={number}
              items={s.items}
              onDone={() => setOpen(false)}
            />
          )}
        </DialogContent>
      </Dialog>
    </section>
  );
}

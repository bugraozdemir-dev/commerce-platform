"use client";

import { useQuery } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { carrierNames, shipmentStatusLabels } from "@/lib/labels";
import type { ShipmentData } from "@/lib/types";

export function ShipmentTracking({
  number,
  source,
  token,
}: {
  number: string;
  source: "guest" | "customer";
  token: string | null;
}) {
  const shipments = useQuery({
    queryKey: ["order-shipments", number, source],
    queryFn: () =>
      source === "customer"
        ? api<ShipmentData[]>(`/me/orders/${number}/shipments`)
        : api<ShipmentData[]>("/orders/shipments", {
            method: "POST",
            body: { orderNumber: number, token },
          }),
    // Teslim edilene kadar dakikada bir tazele.
    refetchInterval: (q) =>
      q.state.data?.some((s) => s.status !== "DELIVERED") ? 60_000 : false,
  });

  if (!shipments.data || shipments.data.length === 0) return null;
  const fmt = (iso: string) =>
    new Date(iso).toLocaleString("tr-TR", {
      dateStyle: "medium",
      timeStyle: "short",
    });

  return (
    <section aria-labelledby="o-ship" className="space-y-3">
      <h2 id="o-ship" className="text-lg font-semibold">
        Kargo
      </h2>
      <ul className="space-y-3">
        {shipments.data.map((s, idx) => (
          <li key={idx} className="space-y-1 rounded-xl border p-4 text-sm">
            <p className="font-medium">
              {shipmentStatusLabels[s.status] ?? s.status}
            </p>
            <p className="text-muted-foreground">
              {carrierNames[s.carrierCode] ?? s.carrierCode}
              {s.trackingNumber && (
                <>
                  {" "}
                  · Takip no:{" "}
                  <span className="font-mono text-foreground">
                    {s.trackingNumber}
                  </span>
                </>
              )}
            </p>
            {s.shippedAt && (
              <p className="text-muted-foreground">
                Kargoya verildi: {fmt(s.shippedAt)}
              </p>
            )}
            {s.deliveredAt && (
              <p className="text-muted-foreground">
                Teslim edildi: {fmt(s.deliveredAt)}
              </p>
            )}
            <ul className="list-inside list-disc text-muted-foreground">
              {s.items.map((i, k) => (
                <li key={k}>
                  {i.quantity} × {i.productName} ({i.variantName})
                </li>
              ))}
            </ul>
          </li>
        ))}
      </ul>
    </section>
  );
}

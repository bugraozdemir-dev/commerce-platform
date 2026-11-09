"use client";

import { useState } from "react";
import Link from "next/link";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api, ApiError } from "@/lib/api";
import { formatDateTime } from "@/lib/format";
import { label, shipmentStatusLabels } from "@/lib/labels";
import { invalidateAllOrders } from "@/lib/order-queries";
import type { SandboxShippingOverview } from "@/lib/types";
import { Button } from "@/components/ui/button";
import { Label } from "@/components/ui/label";
import {
  Table,
  TableBody,
  TableCell,
  TableHead,
  TableHeader,
  TableRow,
} from "@/components/ui/table";

const behaviors: Record<string, string> = {
  NORMAL: "Normal (etiket oluşur)",
  REJECT: "Kargo firması gönderiyi reddeder",
  TIMEOUT_BEFORE: "Zaman aşımı (istek ulaşmadı)",
  TIMEOUT_AFTER: "Zaman aşımı (gönderi oluştu, yanıt kayboldu)",
};

type Last = { id: string; type: string; eventId: string };

export function SandboxShippingPanel() {
  const queryClient = useQueryClient();
  const [selected, setSelected] = useState<string | null>(null);
  const [log, setLog] = useState<string[]>([]);
  const [last, setLast] = useState<Last | null>(null);

  const overview = useQuery({
    queryKey: ["sandbox-shipping"],
    queryFn: () => api<SandboxShippingOverview>("/sandbox/shipping/overview"),
    retry: false,
  });

  const addLog = (text: string) =>
    setLog((l) =>
      [`${new Date().toLocaleTimeString("tr-TR")}  ${text}`, ...l].slice(0, 10),
    );
  const action = useMutation({
    mutationFn: (a: { text: string; run: () => Promise<string> }) => a.run(),
    onSuccess: (result, a) => {
      addLog(`${a.text} → ${result}`);
      invalidateAllOrders(queryClient);
      queryClient.invalidateQueries({ queryKey: ["sandbox-shipping"] });
    },
    onError: (e, a) =>
      addLog(
        `${a.text} → HATA: ${e instanceof ApiError ? e.message : "bağlantı hatası"}`,
      ),
  });
  const busy = action.isPending;

  // Gerçek kargo sağlayıcısı etkinse uçlar yoktur (404): bölüm hiç görünmez.
  if (overview.isPending || overview.error) return null;
  const o = overview.data;

  const sendEvent = (
    id: string,
    orderNumber: string,
    type: string,
    eventId?: string,
  ) =>
    action.mutate({
      text: `${eventId ? "TEKRAR: " : ""}Gönderi ${orderNumber} ${type === "PICKED_UP" ? "kargoya teslim" : "teslim edildi"}`,
      run: async () => {
        const res = await api<{ eventId: string; result: string }>(
          `/sandbox/shipping/shipments/${id}/events`,
          {
            method: "POST",
            body: { type, eventId: eventId ?? null },
          },
        );
        setLast({ id, type, eventId: res.eventId });
        return res.result;
      },
    });

  return (
    <section className="space-y-3 border-t pt-6">
      <h2 className="text-lg font-semibold">Kargo (sandbox)</h2>
      <p className="text-sm text-muted-foreground">
        Sağlayıcıda {o.shipmentCount} gönderi kayıtlı (uygulama yeniden
        başlayınca sıfırlanır). Olaylar gerçek kargo webhook yolundan, geçerli
        imzayla geçer.
      </p>

      <div className="flex flex-wrap items-end gap-2">
        <div className="space-y-2">
          <Label htmlFor="cargo-behavior">Sıradaki gönderi oluşturma</Label>
          <select
            id="cargo-behavior"
            className="h-9 w-72 rounded-md border border-input bg-background px-3 text-sm"
            value={selected ?? o.behavior}
            onChange={(e) => setSelected(e.target.value)}
          >
            {Object.entries(behaviors).map(([v, text]) => (
              <option key={v} value={v}>
                {text}
              </option>
            ))}
          </select>
        </div>
        <Button
          variant="outline"
          disabled={busy}
          onClick={() =>
            action.mutate({
              text: "Kargo davranışı ayarla",
              run: async () => {
                await api("/sandbox/shipping/behavior", {
                  method: "PUT",
                  body: { behavior: selected ?? o.behavior },
                });
                setSelected(null);
                return "uygulandı (tek seferlik)";
              },
            })
          }
        >
          Uygula
        </Button>
      </div>

      {o.shipments.length === 0 ? (
        <p className="text-sm text-muted-foreground">
          Henüz gönderi yok. Siparişte &quot;Gönderi oluştur&quot; ile başlatın.
        </p>
      ) : (
        <Table>
          <TableHeader>
            <TableRow>
              <TableHead>Sipariş</TableHead>
              <TableHead>Durum</TableHead>
              <TableHead>Takip</TableHead>
              <TableHead>Olay gönder (webhook)</TableHead>
            </TableRow>
          </TableHeader>
          <TableBody>
            {o.shipments.map((s) => (
              <TableRow key={s.id}>
                <TableCell className="font-mono">
                  <Link
                    href={`/orders/${s.orderNumber}`}
                    className="hover:underline"
                  >
                    {s.orderNumber}
                  </Link>
                  <div className="text-xs text-muted-foreground">
                    {formatDateTime(s.createdAt)}
                  </div>
                </TableCell>
                <TableCell>{label(shipmentStatusLabels, s.status)}</TableCell>
                <TableCell className="font-mono text-xs">
                  {s.trackingNumber ?? "—"}
                </TableCell>
                <TableCell className="space-x-1">
                  <Button
                    size="sm"
                    disabled={busy}
                    onClick={() => sendEvent(s.id, s.orderNumber, "PICKED_UP")}
                  >
                    Kargo teslim aldı
                  </Button>
                  <Button
                    size="sm"
                    variant="outline"
                    disabled={busy}
                    onClick={() => sendEvent(s.id, s.orderNumber, "DELIVERED")}
                  >
                    Teslim edildi
                  </Button>
                </TableCell>
              </TableRow>
            ))}
          </TableBody>
        </Table>
      )}

      <div className="flex flex-wrap items-center gap-2">
        <Button
          variant="outline"
          disabled={busy || !last}
          onClick={() => {
            const target = o.shipments.find((s) => s.id === last?.id);
            if (last && target)
              sendEvent(last.id, target.orderNumber, last.type, last.eventId);
          }}
        >
          Son olayı aynı kimlikle tekrar gönder
        </Button>
        <span className="text-xs text-muted-foreground">
          {last ? "Beklenen sonuç: DUPLICATE." : "Önce bir olay gönderin."}
        </span>
      </div>

      {log.length > 0 && (
        <pre className="max-h-48 overflow-auto rounded-md border p-3 text-xs">
          {log.join("\n")}
        </pre>
      )}
    </section>
  );
}

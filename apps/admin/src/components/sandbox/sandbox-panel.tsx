"use client";

import { useState } from "react";
import Link from "next/link";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api, ApiError } from "@/lib/api";
import { formatDateTime } from "@/lib/format";
import { label, paymentStatusLabels, refundStatusLabels } from "@/lib/labels";
import { formatMinor } from "@/lib/money";
import { invalidateAllOrders } from "@/lib/order-queries";
import type {
  SandboxOverview,
  SandboxPayment,
  SandboxRefund,
} from "@/lib/types";
import { QueryError } from "@/components/query-error";
import { Badge } from "@/components/ui/badge";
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

const paymentBehaviors: Record<string, string> = {
  NORMAL: "Normal (ödeme PENDING olur)",
  REJECT: "Sağlayıcı ödemeyi reddeder",
  TIMEOUT_BEFORE_CREATE: "Zaman aşımı (istek sağlayıcıya ulaşmadı)",
  TIMEOUT_AFTER_CREATE: "Zaman aşımı (ödeme oluştu, yanıt kayboldu)",
};

const refundBehaviors: Record<string, string> = {
  NORMAL: "Normal (iade PENDING olur)",
  INSTANT: "İade anında tamamlanır",
  REJECT: "Sağlayıcı iadeyi reddeder",
  TIMEOUT_BEFORE: "Zaman aşımı (istek ulaşmadı)",
  TIMEOUT_AFTER: "Zaman aşımı (iade oluştu, yanıt kayboldu)",
};

type EventResult = { eventId: string; result: string };
type LastEvent = {
  kind: "payment" | "refund";
  id: string;
  type: string;
  eventId: string;
  amountMinor?: number;
  text: string;
};

export function SandboxPanel() {
  const queryClient = useQueryClient();
  const [log, setLog] = useState<string[]>([]);
  const [lastEvent, setLastEvent] = useState<LastEvent | null>(null);
  const [orderNumber, setOrderNumber] = useState("");
  const [payBehavior, setPayBehavior] = useState<string | null>(null);
  const [refundBehavior, setRefundBehavior] = useState<string | null>(null);

  const overview = useQuery({
    queryKey: ["sandbox"],
    queryFn: () => api<SandboxOverview>("/sandbox/overview"),
  });

  const addLog = (text: string) =>
    setLog((l) =>
      [`${new Date().toLocaleTimeString("tr-TR")}  ${text}`, ...l].slice(0, 12),
    );

  const action = useMutation({
    mutationFn: async (a: { text: string; run: () => Promise<string> }) =>
      a.run(),
    onSuccess: (result, a) => {
      addLog(`${a.text} → ${result}`);
      invalidateAllOrders(queryClient);
    },
    onError: (e, a) =>
      addLog(
        `${a.text} → HATA: ${e instanceof ApiError ? e.message : "bağlantı hatası"}`,
      ),
  });
  const busy = action.isPending;
  const perform = (text: string, run: () => Promise<string>) =>
    action.mutate({ text, run });

  if (overview.isPending)
    return <p className="text-muted-foreground">Yükleniyor...</p>;
  if (overview.error) {
    if (overview.error instanceof ApiError && overview.error.status === 404) {
      return (
        <p role="alert" className="rounded-md border p-4 text-sm">
          Sandbox araçları kapalı: gerçek bir ödeme sağlayıcısı etkin. Bu ekran
          yalnızca sandbox sağlayıcıyla çalışır.
        </p>
      );
    }
    return <QueryError error={overview.error} what="Sandbox durumu" />;
  }
  const o = overview.data;

  const sendEvent = (
    kind: "payment" | "refund",
    id: string,
    text: string,
    type: string,
    opts?: { eventId?: string; amountMinor?: number },
  ) =>
    perform(text, async () => {
      const res = await api<EventResult>(
        `/sandbox/${kind === "payment" ? "payments" : "refunds"}/${id}/events`,
        {
          method: "POST",
          body: {
            type,
            eventId: opts?.eventId ?? null,
            amountMinor: opts?.amountMinor ?? null,
          },
        },
      );
      setLastEvent({
        kind,
        id,
        type,
        eventId: res.eventId,
        amountMinor: opts?.amountMinor,
        text,
      });
      return `${res.result} (olay ${res.eventId.slice(0, 22)}…)`;
    });

  const simple = (text: string, path: string, body?: unknown) =>
    perform(text, async () => {
      await api(path, { method: "POST", body: body ?? {} });
      return "tamam";
    });

  const jobs = (text: string, path: string) =>
    perform(text, async () => {
      const res = await api<Record<string, number>>(path, {
        method: "POST",
        body: {},
      });
      return Object.entries(res)
        .map(([k, v]) => `${k}: ${v}`)
        .join(", ");
    });

  const applyBehavior = () =>
    perform("Davranış ayarla", async () => {
      await api("/sandbox/behavior", {
        method: "PUT",
        body: {
          payment: payBehavior ?? o.paymentBehavior,
          refund: refundBehavior ?? o.refundBehavior,
        },
      });
      setPayBehavior(null);
      setRefundBehavior(null);
      return "uygulandı";
    });

  return (
    <div className="space-y-8">
      <p
        role="note"
        className="rounded-md border border-amber-500/50 p-3 text-sm"
      >
        <strong>Yalnızca geliştirme:</strong> bu ekran sahte (sandbox)
        sağlayıcıyı yönetir, gerçek para yoktur. Gönderilen olaylar gerçek
        webhook yolundan, geçerli imzayla geçer; tekrar, tutar uyuşmazlığı ve
        çelişki kuralları aynen çalışır.
      </p>

      <section className="space-y-3">
        <h2 className="text-lg font-semibold">Sıradaki davranış</h2>
        <p className="text-sm text-muted-foreground">
          Seçilen davranış yalnızca <strong>bir sonraki</strong> ödeme/iade
          oluşturma çağrısı için geçerlidir, sonra normale döner. Sağlayıcıda{" "}
          {o.paymentCount} ödeme, {o.refundCount} iade kayıtlı (uygulama yeniden
          başlayınca sıfırlanır).
        </p>
        <div className="grid gap-4 sm:grid-cols-2">
          <div className="space-y-2">
            <Label htmlFor="pay-behavior">Ödeme oluşturma</Label>
            <select
              id="pay-behavior"
              className="h-9 w-full rounded-md border border-input bg-background px-3 text-sm"
              value={payBehavior ?? o.paymentBehavior}
              onChange={(e) => setPayBehavior(e.target.value)}
            >
              {Object.entries(paymentBehaviors).map(([v, text]) => (
                <option key={v} value={v}>
                  {text}
                </option>
              ))}
            </select>
          </div>
          <div className="space-y-2">
            <Label htmlFor="refund-behavior">İade oluşturma</Label>
            <select
              id="refund-behavior"
              className="h-9 w-full rounded-md border border-input bg-background px-3 text-sm"
              value={refundBehavior ?? o.refundBehavior}
              onChange={(e) => setRefundBehavior(e.target.value)}
            >
              {Object.entries(refundBehaviors).map(([v, text]) => (
                <option key={v} value={v}>
                  {text}
                </option>
              ))}
            </select>
          </div>
        </div>
        <Button variant="outline" disabled={busy} onClick={applyBehavior}>
          Uygula
        </Button>
      </section>

      <section className="space-y-3">
        <div className="flex items-center justify-between">
          <h2 className="text-lg font-semibold">Ödemeler (son 20)</h2>
          <Button
            variant="outline"
            size="sm"
            onClick={() => overview.refetch()}
          >
            Yenile
          </Button>
        </div>
        {o.payments.length === 0 ? (
          <p className="text-sm text-muted-foreground">
            Henüz ödeme yok. Önce bir sipariş verip ödemeyi başlatın.
          </p>
        ) : (
          <Table>
            <TableHeader>
              <TableRow>
                <TableHead>Sipariş</TableHead>
                <TableHead>Durum</TableHead>
                <TableHead className="text-right">Tutar</TableHead>
                <TableHead>Olay gönder (webhook)</TableHead>
                <TableHead>Diğer</TableHead>
              </TableRow>
            </TableHeader>
            <TableBody>
              {o.payments.map((p: SandboxPayment) => (
                <TableRow key={p.id}>
                  <TableCell className="font-mono">
                    <Link
                      href={`/orders/${p.orderNumber}`}
                      className="hover:underline"
                    >
                      {p.orderNumber}
                    </Link>
                    <div className="text-xs text-muted-foreground">
                      {formatDateTime(p.createdAt)}
                    </div>
                  </TableCell>
                  <TableCell>
                    {label(paymentStatusLabels, p.status)}
                    {p.needsReview && (
                      <Badge variant="destructive" className="ml-2">
                        İncelemede
                      </Badge>
                    )}
                  </TableCell>
                  <TableCell className="text-right">
                    {formatMinor(p.amountMinor)}
                    {p.refundedMinor > 0 && (
                      <div className="text-xs text-muted-foreground">
                        İade: {formatMinor(p.refundedMinor)}
                      </div>
                    )}
                  </TableCell>
                  <TableCell className="space-x-1">
                    <Button
                      size="sm"
                      disabled={busy}
                      onClick={() =>
                        sendEvent(
                          "payment",
                          p.id,
                          `Ödeme ${p.orderNumber} başarılı`,
                          "SUCCEEDED",
                        )
                      }
                    >
                      Başarılı
                    </Button>
                    <Button
                      size="sm"
                      variant="outline"
                      disabled={busy}
                      onClick={() =>
                        sendEvent(
                          "payment",
                          p.id,
                          `Ödeme ${p.orderNumber} başarısız`,
                          "FAILED",
                        )
                      }
                    >
                      Başarısız
                    </Button>
                    <Button
                      size="sm"
                      variant="outline"
                      disabled={busy}
                      onClick={() =>
                        sendEvent(
                          "payment",
                          p.id,
                          `Ödeme ${p.orderNumber} iptal`,
                          "CANCELLED",
                        )
                      }
                    >
                      İptal
                    </Button>
                    <Button
                      size="sm"
                      variant="outline"
                      disabled={busy}
                      onClick={() =>
                        sendEvent(
                          "payment",
                          p.id,
                          `Ödeme ${p.orderNumber} başarılı (tutar -1 kuruş)`,
                          "SUCCEEDED",
                          { amountMinor: p.amountMinor - 1 },
                        )
                      }
                    >
                      Tutar uyuşmazlığı
                    </Button>
                  </TableCell>
                  <TableCell className="space-x-1">
                    <Button
                      size="sm"
                      variant="ghost"
                      disabled={busy}
                      onClick={() =>
                        simple(
                          `Sağlayıcıda ${p.orderNumber} = başarılı`,
                          `/sandbox/payments/${p.id}/remote-status`,
                          { status: "SUCCEEDED" },
                        )
                      }
                    >
                      Sağlayıcıda: başarılı
                    </Button>
                    <Button
                      size="sm"
                      variant="ghost"
                      disabled={busy}
                      onClick={() =>
                        simple(
                          `Sağlayıcıda ${p.orderNumber} = başarısız`,
                          `/sandbox/payments/${p.id}/remote-status`,
                          { status: "FAILED" },
                        )
                      }
                    >
                      Sağlayıcıda: başarısız
                    </Button>
                    <Button
                      size="sm"
                      variant="ghost"
                      disabled={busy}
                      onClick={() =>
                        simple(
                          `Ödeme ${p.orderNumber} 1 saat yaşlandı`,
                          `/sandbox/payments/${p.id}/age`,
                        )
                      }
                    >
                      Yaşlandır
                    </Button>
                  </TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        )}
      </section>

      <section className="space-y-3">
        <h2 className="text-lg font-semibold">İadeler (son 20)</h2>
        {o.refunds.length === 0 ? (
          <p className="text-sm text-muted-foreground">Henüz iade yok.</p>
        ) : (
          <Table>
            <TableHeader>
              <TableRow>
                <TableHead>Sipariş</TableHead>
                <TableHead>Durum</TableHead>
                <TableHead className="text-right">Tutar</TableHead>
                <TableHead>Olay gönder (webhook)</TableHead>
                <TableHead>Diğer</TableHead>
              </TableRow>
            </TableHeader>
            <TableBody>
              {o.refunds.map((r: SandboxRefund) => (
                <TableRow key={r.id}>
                  <TableCell className="font-mono">
                    <Link
                      href={`/orders/${r.orderNumber}`}
                      className="hover:underline"
                    >
                      {r.orderNumber}
                    </Link>
                    <div className="text-xs text-muted-foreground">
                      {formatDateTime(r.createdAt)}
                    </div>
                  </TableCell>
                  <TableCell>{label(refundStatusLabels, r.status)}</TableCell>
                  <TableCell className="text-right">
                    {formatMinor(r.amountMinor)}
                  </TableCell>
                  <TableCell className="space-x-1">
                    <Button
                      size="sm"
                      disabled={busy}
                      onClick={() =>
                        sendEvent(
                          "refund",
                          r.id,
                          `İade ${r.orderNumber} başarılı`,
                          "REFUND_SUCCEEDED",
                        )
                      }
                    >
                      İade başarılı
                    </Button>
                    <Button
                      size="sm"
                      variant="outline"
                      disabled={busy}
                      onClick={() =>
                        sendEvent(
                          "refund",
                          r.id,
                          `İade ${r.orderNumber} başarısız`,
                          "REFUND_FAILED",
                        )
                      }
                    >
                      İade başarısız
                    </Button>
                    <Button
                      size="sm"
                      variant="outline"
                      disabled={busy}
                      onClick={() =>
                        sendEvent(
                          "refund",
                          r.id,
                          `İade ${r.orderNumber} başarılı (tutar -1 kuruş)`,
                          "REFUND_SUCCEEDED",
                          { amountMinor: r.amountMinor - 1 },
                        )
                      }
                    >
                      Tutar uyuşmazlığı
                    </Button>
                  </TableCell>
                  <TableCell className="space-x-1">
                    <Button
                      size="sm"
                      variant="ghost"
                      disabled={busy}
                      onClick={() =>
                        simple(
                          `Sağlayıcıda iade ${r.orderNumber} = başarılı`,
                          `/sandbox/refunds/${r.id}/remote-status`,
                          { status: "SUCCEEDED" },
                        )
                      }
                    >
                      Sağlayıcıda: başarılı
                    </Button>
                    <Button
                      size="sm"
                      variant="ghost"
                      disabled={busy}
                      onClick={() =>
                        simple(
                          `İade ${r.orderNumber} 1 saat yaşlandı`,
                          `/sandbox/refunds/${r.id}/age`,
                        )
                      }
                    >
                      Yaşlandır
                    </Button>
                  </TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        )}
      </section>

      <section className="space-y-3">
        <h2 className="text-lg font-semibold">Tekrar ve işler</h2>
        <div className="flex flex-wrap items-center gap-2">
          <Button
            variant="outline"
            disabled={busy || !lastEvent}
            onClick={() =>
              lastEvent &&
              sendEvent(
                lastEvent.kind,
                lastEvent.id,
                `TEKRAR: ${lastEvent.text}`,
                lastEvent.type,
                {
                  eventId: lastEvent.eventId,
                  amountMinor: lastEvent.amountMinor,
                },
              )
            }
          >
            Son olayı aynı kimlikle tekrar gönder
          </Button>
          <span className="text-xs text-muted-foreground">
            {lastEvent
              ? `Son olay: ${lastEvent.text} (${lastEvent.eventId.slice(0, 22)}…). Beklenen sonuç: DUPLICATE.`
              : "Önce bir olay gönderin."}
          </span>
        </div>
        <div className="flex flex-wrap gap-2">
          <Button
            variant="outline"
            disabled={busy}
            onClick={() =>
              jobs("Uzlaştırmayı çalıştır", "/sandbox/jobs/reconcile")
            }
          >
            Uzlaştırmayı şimdi çalıştır
          </Button>
          <Button
            variant="outline"
            disabled={busy}
            onClick={() =>
              jobs("Süresi dolanları işle", "/sandbox/jobs/expire")
            }
          >
            Süresi dolanları şimdi işle
          </Button>
        </div>
        <p className="text-xs text-muted-foreground">
          Uzlaştırma yalnızca 10 dakikadan eski açık ödeme/iadelere bakar: önce
          &quot;Sağlayıcıda&quot; durumunu ayarlayıp kaydı
          &quot;Yaşlandır&quot;, sonra çalıştırın.
        </p>
        <form
          className="flex flex-wrap items-end gap-2"
          onSubmit={(e) => {
            e.preventDefault();
            if (orderNumber.trim())
              simple(
                `${orderNumber.trim()} ödeme penceresi kapatıldı`,
                `/sandbox/orders/${encodeURIComponent(orderNumber.trim())}/expire-window`,
              );
          }}
        >
          <div className="space-y-2">
            <Label htmlFor="expire-order">
              Ödeme bekleyen siparişin penceresini kapat
            </Label>
            <Input
              id="expire-order"
              className="w-56 font-mono"
              placeholder="SP-2026-000001"
              value={orderNumber}
              onChange={(e) => setOrderNumber(e.target.value)}
            />
          </div>
          <Button
            type="submit"
            variant="outline"
            disabled={busy || !orderNumber.trim()}
          >
            Pencereyi kapat
          </Button>
        </form>
      </section>

      <section className="space-y-2">
        <h2 className="text-lg font-semibold">İşlem günlüğü</h2>
        {log.length === 0 ? (
          <p className="text-sm text-muted-foreground">
            Henüz işlem yapılmadı.
          </p>
        ) : (
          <pre className="max-h-64 overflow-auto rounded-md border p-3 text-xs">
            {log.join("\n")}
          </pre>
        )}
      </section>
    </div>
  );
}

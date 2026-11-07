"use client";

import { useState } from "react";
import { keepPreviousData, useQuery } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { formatDateTime } from "@/lib/format";
import { promotionStateLabels } from "@/lib/labels";
import { formatMinor } from "@/lib/money";
import type { PageResponse, Promotion } from "@/lib/types";
import { PromotionForm } from "@/components/promotions/promotion-form";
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
import {
  Table,
  TableBody,
  TableCell,
  TableHead,
  TableHeader,
  TableRow,
} from "@/components/ui/table";

const PAGE_SIZE = 20;

const stateVariant = (state: string): "default" | "secondary" | "outline" =>
  state === "ACTIVE" ? "default" : state === "ENDED" ? "outline" : "secondary";

export function PromotionManager() {
  const [page, setPage] = useState(0);
  const [editing, setEditing] = useState<Promotion | "new" | null>(null);

  const { data, isPending, isFetching, error } = useQuery({
    queryKey: ["promotions", { page }],
    queryFn: () =>
      api<PageResponse<Promotion>>(
        `/promotions?page=${page}&size=${PAGE_SIZE}`,
      ),
    placeholderData: keepPreviousData,
  });

  if (error) return <QueryError error={error} what="Kampanyalar" />;
  if (isPending) return <p className="text-muted-foreground">Yükleniyor...</p>;

  return (
    <div className="space-y-4">
      <div className="flex justify-end">
        <Button onClick={() => setEditing("new")}>Yeni kampanya</Button>
      </div>

      {data.items.length === 0 ? (
        <div className="rounded-lg border border-dashed p-8 text-center text-muted-foreground">
          Henüz kampanya yok.
        </div>
      ) : (
        <div aria-busy={isFetching}>
          <Table>
            <TableHeader>
              <TableRow>
                <TableHead>Kampanya</TableHead>
                <TableHead>Kupon</TableHead>
                <TableHead>İndirim</TableHead>
                <TableHead>Kitle / hedef</TableHead>
                <TableHead>Dönem</TableHead>
                <TableHead className="text-right">Kullanım</TableHead>
                <TableHead>Durum</TableHead>
                <TableHead className="text-right">İşlem</TableHead>
              </TableRow>
            </TableHeader>
            <TableBody>
              {data.items.map((p) => (
                <TableRow key={p.id}>
                  <TableCell>
                    <div className="font-medium">{p.name}</div>
                    <div className="text-xs text-muted-foreground">
                      Öncelik {p.priority}
                      {p.stackable ? " · birleşebilir" : ""}
                    </div>
                  </TableCell>
                  <TableCell className="font-mono text-xs">
                    {p.couponCode ?? "otomatik"}
                  </TableCell>
                  <TableCell>
                    {p.effectType === "PERCENT"
                      ? `%${p.percent}`
                      : formatMinor(p.amountMinor ?? 0)}
                  </TableCell>
                  <TableCell className="text-sm">
                    <div>
                      {p.groupCodes.length > 0
                        ? p.groupCodes.join(", ")
                        : "Herkes"}
                    </div>
                    <div className="text-xs text-muted-foreground">
                      {p.targets.length > 0
                        ? `${p.targets.length} hedef`
                        : "Tüm ürünler"}
                    </div>
                  </TableCell>
                  <TableCell className="text-xs">
                    <div>
                      {p.startsAt ? formatDateTime(p.startsAt) : "Hemen"}
                    </div>
                    <div className="text-muted-foreground">
                      → {p.endsAt ? formatDateTime(p.endsAt) : "süresiz"}
                    </div>
                  </TableCell>
                  <TableCell className="text-right">
                    {p.usageCount}
                    {p.usageLimitTotal != null ? ` / ${p.usageLimitTotal}` : ""}
                  </TableCell>
                  <TableCell>
                    <Badge variant={stateVariant(p.state)}>
                      {promotionStateLabels[p.state] ?? p.state}
                    </Badge>
                  </TableCell>
                  <TableCell className="text-right">
                    <Button
                      variant="outline"
                      size="sm"
                      onClick={() => setEditing(p)}
                    >
                      Düzenle
                    </Button>
                  </TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
          <div className="mt-4 flex items-center justify-between text-sm">
            <span className="text-muted-foreground">
              Sayfa {data.page + 1} / {Math.max(data.totalPages, 1)} ·{" "}
              {data.totalElements} kampanya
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
        open={editing !== null}
        onOpenChange={(open) => !open && setEditing(null)}
      >
        <DialogContent className="max-h-[90vh] overflow-y-auto sm:max-w-3xl">
          <DialogHeader>
            <DialogTitle>
              {editing === "new" ? "Yeni kampanya" : "Kampanyayı düzenle"}
            </DialogTitle>
            <DialogDescription>
              İndirim ilanı ve kampanya koşullarının gösterimi için hukuk
              danışmanınızın yönlendirmesini alın. Kampanya silinmez, pasife
              alınır.
            </DialogDescription>
          </DialogHeader>
          {editing !== null && (
            <PromotionForm
              key={editing === "new" ? "new" : editing.id}
              promotion={editing === "new" ? undefined : editing}
              onDone={() => setEditing(null)}
            />
          )}
        </DialogContent>
      </Dialog>
    </div>
  );
}

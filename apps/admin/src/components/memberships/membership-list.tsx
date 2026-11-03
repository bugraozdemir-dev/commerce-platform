"use client";

import { useState } from "react";
import { keepPreviousData, useQuery } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { formatDate, formatDateTime } from "@/lib/format";
import type { MembershipStatus, PageResponse, ReviewItem } from "@/lib/types";
import {
   ApproveConfirm,
   ReasonForm,
} from "@/components/memberships/decision-forms";
import { DocumentViewer } from "@/components/memberships/document-viewer";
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

const statusLabels: Record<MembershipStatus, string> = {
   PENDING: "Bekliyor",
   APPROVED: "Onaylı",
   REJECTED: "Reddedildi",
   REVOKED: "İptal edildi",
   EXPIRED: "Süresi doldu",
   WITHDRAWN: "Geri çekildi",
};
const statusVariants: Record<
   MembershipStatus,
   "default" | "secondary" | "destructive" | "outline"
> = {
   PENDING: "secondary",
   APPROVED: "default",
   REJECTED: "destructive",
   REVOKED: "destructive",
   EXPIRED: "outline",
   WITHDRAWN: "outline",
};

type DialogKind = "document" | "approve" | "reject" | "revoke";
type DialogState = { kind: DialogKind; item: ReviewItem } | null;

const dialogTitles: Record<DialogKind, string> = {
   document: "Başvuru belgesi",
   approve: "Başvuruyu onayla",
   reject: "Başvuruyu reddet",
   revoke: "Üyeliği iptal et",
};

export function MembershipList() {
   const [status, setStatus] = useState<MembershipStatus | "all">("PENDING");
   const [page, setPage] = useState(0);
   const [dialog, setDialog] = useState<DialogState>(null);
   const close = () => setDialog(null);

   const { data, isPending, isFetching, error } = useQuery({
      queryKey: ["memberships", { status, page }],
      queryFn: () => {
         const params = new URLSearchParams({
            status,
            page: String(page),
            size: String(PAGE_SIZE),
         });
         return api<PageResponse<ReviewItem>>(`/group-memberships?${params}`);
      },
      placeholderData: keepPreviousData,
   });

   if (error) return <QueryError error={error} what="Başvurular" />;

   return (
      <div className="space-y-4">
         <div className="flex items-center gap-2">
            <label
               htmlFor="status-filter"
               className="text-sm text-muted-foreground"
            >
               Durum
            </label>
            <select
               id="status-filter"
               className="h-9 rounded-md border border-input bg-background px-3 text-sm"
               value={status}
               onChange={(e) => {
                  setPage(0);
                  setStatus(e.target.value as MembershipStatus | "all");
               }}
            >
               <option value="PENDING">Bekleyenler</option>
               <option value="APPROVED">Onaylılar</option>
               <option value="REJECTED">Reddedilenler</option>
               <option value="REVOKED">İptal edilenler</option>
               <option value="WITHDRAWN">Geri çekilenler</option>
               <option value="EXPIRED">Süresi dolanlar</option>
               <option value="all">Tümü</option>
            </select>
         </div>

         {isPending ? (
            <p className="text-muted-foreground">Yükleniyor...</p>
         ) : data.items.length === 0 ? (
            <div className="rounded-lg border border-dashed p-8 text-center text-muted-foreground">
               {status === "PENDING"
                  ? "Bekleyen başvuru yok."
                  : "Bu durumda başvuru yok."}
            </div>
         ) : (
            <div aria-busy={isFetching}>
               <Table>
                  <TableHeader>
                     <TableRow>
                        <TableHead>Başvuru</TableHead>
                        <TableHead>Müşteri</TableHead>
                        <TableHead>Grup</TableHead>
                        <TableHead>Durum</TableHead>
                        <TableHead className="text-right">İşlem</TableHead>
                     </TableRow>
                  </TableHeader>
                  <TableBody>
                     {data.items.map((m) => (
                        <TableRow key={m.id}>
                           <TableCell>{formatDateTime(m.appliedAt)}</TableCell>
                           <TableCell>
                              <div className="font-medium">
                                 {m.customerName}
                              </div>
                              <div className="text-xs text-muted-foreground">
                                 {m.customerEmail}
                              </div>
                           </TableCell>
                           <TableCell>{m.groupName}</TableCell>
                           <TableCell>
                              <Badge variant={statusVariants[m.status]}>
                                 {statusLabels[m.status]}
                              </Badge>
                              {m.status === "APPROVED" && (
                                 <div className="mt-1 text-xs text-muted-foreground">
                                    Geçerlilik: {formatDate(m.validUntil)}
                                 </div>
                              )}
                           </TableCell>
                           <TableCell className="space-x-2 text-right">
                              {m.status === "PENDING" && (
                                 <>
                                    {m.hasDocument && (
                                       <Button
                                          variant="outline"
                                          size="sm"
                                          onClick={() =>
                                             setDialog({
                                                kind: "document",
                                                item: m,
                                             })
                                          }
                                       >
                                          Belgeyi gör
                                       </Button>
                                    )}
                                    <Button
                                       size="sm"
                                       onClick={() =>
                                          setDialog({
                                             kind: "approve",
                                             item: m,
                                          })
                                       }
                                    >
                                       Onayla
                                    </Button>
                                    <Button
                                       variant="outline"
                                       size="sm"
                                       onClick={() =>
                                          setDialog({ kind: "reject", item: m })
                                       }
                                    >
                                       Reddet
                                    </Button>
                                 </>
                              )}
                              {m.status === "APPROVED" && (
                                 <Button
                                    variant="outline"
                                    size="sm"
                                    onClick={() =>
                                       setDialog({ kind: "revoke", item: m })
                                    }
                                 >
                                    İptal et
                                 </Button>
                              )}
                           </TableCell>
                        </TableRow>
                     ))}
                  </TableBody>
               </Table>

               <div className="mt-4 flex items-center justify-between text-sm">
                  <span className="text-muted-foreground">
                     Sayfa {data.page + 1} / {Math.max(data.totalPages, 1)} ·{" "}
                     {data.totalElements} başvuru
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
            <DialogContent className="max-h-[90vh] overflow-y-auto sm:max-w-xl">
               <DialogHeader>
                  <DialogTitle>
                     {dialog ? dialogTitles[dialog.kind] : ""}
                  </DialogTitle>
                  <DialogDescription>
                     {dialog?.kind === "document"
                        ? `${dialog.item.customerName} · ${dialog.item.groupName}`
                        : "Bu işlem müşteriye e-postayla bildirilir ve denetim kaydına yazılır."}
                  </DialogDescription>
               </DialogHeader>
               {dialog?.kind === "document" && (
                  <DocumentViewer
                     key={dialog.item.id}
                     membershipId={dialog.item.id}
                  />
               )}
               {dialog?.kind === "approve" && (
                  <ApproveConfirm
                     key={dialog.item.id}
                     item={dialog.item}
                     onDone={close}
                  />
               )}
               {(dialog?.kind === "reject" || dialog?.kind === "revoke") && (
                  <ReasonForm
                     key={`${dialog.item.id}-${dialog.kind}`}
                     item={dialog.item}
                     action={dialog.kind as "reject" | "revoke"}
                     onDone={close}
                  />
               )}
            </DialogContent>
         </Dialog>
      </div>
   );
}

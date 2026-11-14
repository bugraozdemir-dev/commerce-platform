"use client";

import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api, apiUpload, ApiError } from "@/lib/api";
import { membershipStatusLabels } from "@/lib/labels";
import type { GroupData, MembershipData } from "@/lib/types";
import { Button } from "@/components/ui/button";

const MAX_BYTES = 5 * 1024 * 1024;
const ALLOWED = ["application/pdf", "image/jpeg", "image/png"];
const date = (iso: string) => new Date(iso).toLocaleDateString("tr-TR");
const errorText = (e: unknown) =>
  e instanceof ApiError ? e.message : "Bağlantı hatası. Lütfen tekrar deneyin.";

function Apply({ group }: { group: GroupData }) {
  const queryClient = useQueryClient();
  const [file, setFile] = useState<File | null>(null);
  const [error, setError] = useState<string | null>(null);

  const apply = useMutation({
    mutationFn: () => {
      const form = new FormData();
      form.set("groupCode", group.code);
      form.set("document", file as File);
      return apiUpload<MembershipData>("/me/group-memberships", form);
    },
    onSuccess: () => {
      setFile(null);
      setError(null);
      queryClient.invalidateQueries({ queryKey: ["memberships"] });
    },
    onError: (e) =>
      setError(
        e instanceof ApiError && e.code === "DOCUMENT_TOO_LARGE"
          ? "Belge en fazla 5 MB olabilir."
          : errorText(e),
      ),
  });

  function pick(f: File | null) {
    setError(null);
    if (!f) return setFile(null);
    if (f.size > MAX_BYTES) {
      setFile(null);
      return setError("Belge en fazla 5 MB olabilir.");
    }
    if (f.type && !ALLOWED.includes(f.type)) {
      setFile(null);
      return setError("Yalnızca PDF, JPG veya PNG yükleyebilirsiniz.");
    }
    setFile(f);
  }

  return (
    <form
      className="space-y-3"
      onSubmit={(e) => {
        e.preventDefault();
        if (file) apply.mutate();
      }}
    >
      <div className="space-y-1">
        <label htmlFor={`doc-${group.code}`} className="text-sm font-medium">
          Belge (PDF, JPG veya PNG, en çok 5 MB)
        </label>
        <input
          id={`doc-${group.code}`}
          type="file"
          accept=".pdf,.jpg,.jpeg,.png,application/pdf,image/jpeg,image/png"
          onChange={(e) => pick(e.target.files?.[0] ?? null)}
          className="block w-full text-sm file:mr-3 file:rounded-lg file:border file:bg-background file:px-3 file:py-1.5"
        />
      </div>
      {error && (
        <p role="alert" className="text-sm text-destructive">
          {error}
        </p>
      )}
      <Button type="submit" disabled={!file || apply.isPending}>
        {apply.isPending ? "Gönderiliyor..." : "Başvur"}
      </Button>
    </form>
  );
}

export function MembershipsPanel() {
  const queryClient = useQueryClient();
  const [confirming, setConfirming] = useState<string | null>(null);
  const [message, setMessage] = useState<string | null>(null);

  const groups = useQuery({
    queryKey: ["groups"],
    queryFn: () => api<GroupData[]>("/groups"),
  });
  const memberships = useQuery({
    queryKey: ["memberships"],
    queryFn: () => api<MembershipData[]>("/me/group-memberships"),
  });

  const withdraw = useMutation({
    mutationFn: (id: string) =>
      api(`/me/group-memberships/${id}`, { method: "DELETE" }),
    onSuccess: () => {
      setConfirming(null);
      queryClient.invalidateQueries({ queryKey: ["memberships"] });
    },
    onError: (e) => setMessage(errorText(e)),
  });

  if (groups.isPending || memberships.isPending)
    return (
      <div className="h-40 animate-pulse rounded-xl bg-muted" aria-hidden />
    );
  if (groups.error || memberships.error)
    return (
      <p role="alert">
        Üyelik bilgileri yüklenemedi. Lütfen sayfayı yenileyin.
      </p>
    );

  const mine = memberships.data;
  const open = (code: string) =>
    mine.find(
      (m) =>
        m.groupCode === code &&
        (m.status === "PENDING" || m.status === "APPROVED"),
    );

  return (
    <div className="max-w-3xl space-y-8">
      <p className="text-sm text-muted-foreground">
        Öğrenci gibi özel gruplar için başvurabilirsiniz. Onaylanan üyeler,
        ilgili kampanyalardan ödeme adımında otomatik yararlanır. Belgeniz
        yalnızca inceleme için saklanır ve karar verildiğinde silinir.{" "}
        <span className="text-amber-700">
          (Taslak not: aydınlatma metni hukuk danışmanıyla netleştirilecek.)
        </span>
      </p>

      {message && (
        <p role="alert" className="text-sm text-destructive">
          {message}
        </p>
      )}

      <section aria-labelledby="m-mine" className="space-y-3">
        <h2 id="m-mine" className="text-lg font-semibold">
          Başvurularım ve üyeliklerim
        </h2>
        {mine.length === 0 ? (
          <p className="text-muted-foreground">Henüz başvurunuz yok.</p>
        ) : (
          <ul className="space-y-3">
            {mine.map((m) => (
              <li
                key={m.id}
                className="space-y-1 rounded-xl border p-4 text-sm"
              >
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <p className="font-medium">
                    {m.groupName}{" "}
                    <span className="ml-2 rounded-full bg-secondary px-2 py-0.5 text-xs">
                      {membershipStatusLabels[m.status] ?? m.status}
                    </span>
                  </p>
                  {m.status === "PENDING" &&
                    (confirming === m.id ? (
                      <span className="flex gap-2">
                        <Button
                          size="sm"
                          variant="destructive"
                          disabled={withdraw.isPending}
                          onClick={() => {
                            setMessage(null);
                            withdraw.mutate(m.id);
                          }}
                        >
                          Evet, geri çek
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
                        onClick={() => setConfirming(m.id)}
                      >
                        Başvuruyu geri çek
                      </Button>
                    ))}
                </div>
                <p className="text-muted-foreground">
                  Başvuru: {date(m.appliedAt)}
                </p>
                {m.status === "APPROVED" && m.validUntil && (
                  <p className="text-green-700">
                    {date(m.validUntil)} tarihine kadar geçerli.
                  </p>
                )}
                {m.status === "REJECTED" && m.rejectionReason && (
                  <p className="text-destructive">
                    Red nedeni: {m.rejectionReason}
                  </p>
                )}
                {m.status === "EXPIRED" && m.validUntil && (
                  <p className="text-muted-foreground">
                    {date(m.validUntil)} tarihinde sona erdi. Yeniden
                    başvurabilirsiniz.
                  </p>
                )}
              </li>
            ))}
          </ul>
        )}
      </section>

      <section aria-labelledby="m-apply" className="space-y-3">
        <h2 id="m-apply" className="text-lg font-semibold">
          Başvurulabilir gruplar
        </h2>
        {groups.data.length === 0 ? (
          <p className="text-muted-foreground">
            Şu anda başvuruya açık grup yok.
          </p>
        ) : (
          <ul className="space-y-4">
            {groups.data.map((g) => {
              const blocked = open(g.code);
              return (
                <li key={g.code} className="space-y-3 rounded-xl border p-4">
                  <div>
                    <p className="font-medium">{g.name}</p>
                    {g.description && (
                      <p className="text-sm text-muted-foreground">
                        {g.description}
                      </p>
                    )}
                    <p className="text-xs text-muted-foreground">
                      Onaylanan üyelik {g.validityDays} gün geçerlidir.
                    </p>
                  </div>
                  {blocked ? (
                    <p className="text-sm">
                      {blocked.status === "PENDING"
                        ? "Başvurunuz inceleniyor."
                        : "Üyeliğiniz aktif."}
                    </p>
                  ) : (
                    <Apply group={g} />
                  )}
                </li>
              );
            })}
          </ul>
        )}
      </section>
    </div>
  );
}

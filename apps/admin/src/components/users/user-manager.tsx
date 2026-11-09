"use client";

import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api, ApiError } from "@/lib/api";
import { formatDateTime } from "@/lib/format";
import { adminRoleLabels } from "@/lib/labels";
import type { AdminAccount } from "@/lib/types";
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

const errorText = (e: unknown) =>
  e instanceof ApiError ? e.message : "Bağlantı hatası. Lütfen tekrar deneyin.";

function RoleSelect({
  id,
  value,
  onChange,
}: {
  id: string;
  value: string;
  onChange: (v: string) => void;
}) {
  return (
    <select
      id={id}
      className="h-9 w-full rounded-md border border-input bg-background px-3 text-sm"
      value={value}
      onChange={(e) => onChange(e.target.value)}
    >
      {Object.entries(adminRoleLabels).map(([v, text]) => (
        <option key={v} value={v}>
          {text}
        </option>
      ))}
    </select>
  );
}

function InviteForm({ onDone }: { onDone: () => void }) {
  const queryClient = useQueryClient();
  const [email, setEmail] = useState("");
  const [role, setRole] = useState("SUPPORT");
  const [error, setError] = useState<string | null>(null);
  const mutation = useMutation({
    mutationFn: () =>
      api<AdminAccount>("/users", {
        method: "POST",
        body: { email: email.trim(), role },
      }),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ["admin-users"] });
      onDone();
    },
    onError: (e) => setError(errorText(e)),
  });
  return (
    <form
      className="space-y-4"
      onSubmit={(e) => {
        e.preventDefault();
        setError(null);
        mutation.mutate();
      }}
    >
      <div className="space-y-2">
        <Label htmlFor="inv-email">E-posta</Label>
        <Input
          id="inv-email"
          type="email"
          autoComplete="off"
          value={email}
          onChange={(e) => setEmail(e.target.value)}
        />
      </div>
      <div className="space-y-2">
        <Label htmlFor="inv-role">Rol</Label>
        <RoleSelect id="inv-role" value={role} onChange={setRole} />
      </div>
      <p className="text-xs text-muted-foreground">
        Kişiye şifresini kendisinin belirleyeceği bir bağlantı e-postayla gider
        (72 saat geçerli). Şifreyi siz bilmezsiniz.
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
          type="submit"
          disabled={mutation.isPending || email.trim() === ""}
        >
          {mutation.isPending ? "Gönderiliyor..." : "Davet gönder"}
        </Button>
      </div>
    </form>
  );
}

function EditForm({
  account,
  onDone,
}: {
  account: AdminAccount;
  onDone: () => void;
}) {
  const queryClient = useQueryClient();
  const [role, setRole] = useState<string>(account.role);
  const [active, setActive] = useState(account.active);
  const [error, setError] = useState<string | null>(null);
  const [info, setInfo] = useState<string | null>(null);

  const save = useMutation({
    mutationFn: () =>
      api<AdminAccount>(`/users/${account.id}`, {
        method: "PUT",
        body: { role, active },
      }),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ["admin-users"] });
      onDone();
    },
    onError: (e) => setError(errorText(e)),
  });
  const link = useMutation({
    mutationFn: () =>
      api(`/users/${account.id}/send-link`, { method: "POST", body: {} }),
    onSuccess: () => {
      setError(null);
      setInfo(
        account.invited
          ? "Davet bağlantısı yeniden gönderildi."
          : "Şifre sıfırlama bağlantısı gönderildi (2 saat geçerli).",
      );
      queryClient.invalidateQueries({ queryKey: ["admin-users"] });
    },
    onError: (e) => {
      setInfo(null);
      setError(errorText(e));
    },
  });
  const changed = role !== account.role || active !== account.active;

  return (
    <div className="space-y-4">
      <p className="text-sm">{account.email}</p>
      <div className="space-y-2">
        <Label htmlFor="edit-role">Rol</Label>
        <RoleSelect id="edit-role" value={role} onChange={setRole} />
      </div>
      <div className="flex items-center gap-2">
        <input
          id="edit-active"
          type="checkbox"
          className="size-4"
          checked={active}
          onChange={(e) => setActive(e.target.checked)}
        />
        <Label htmlFor="edit-active">Aktif (pasif hesap giriş yapamaz)</Label>
      </div>
      <p className="text-xs text-muted-foreground">
        Rol ya da durum değişince kullanıcının açık oturumları hemen kapanır.
        Kendi rolünüzü değiştiremez, son aktif Sahibi kapatamazsınız.
      </p>

      <div className="rounded-md border p-3">
        <Button
          type="button"
          variant="outline"
          size="sm"
          disabled={link.isPending || !account.active}
          onClick={() => link.mutate()}
        >
          {account.invited
            ? "Daveti yeniden gönder"
            : "Şifre sıfırlama bağlantısı gönder"}
        </Button>
        {info && (
          <p role="status" className="mt-2 text-sm">
            {info}
          </p>
        )}
      </div>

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
          disabled={save.isPending || !changed}
          onClick={() => save.mutate()}
        >
          {save.isPending ? "Kaydediliyor..." : "Kaydet"}
        </Button>
      </div>
    </div>
  );
}

export function UserManager() {
  const [dialog, setDialog] = useState<AdminAccount | "new" | null>(null);
  const { data, isPending, error } = useQuery({
    queryKey: ["admin-users"],
    queryFn: () => api<AdminAccount[]>("/users"),
  });

  if (isPending) return <p className="text-muted-foreground">Yükleniyor...</p>;
  if (error) return <QueryError error={error} what="Yönetici hesapları" />;

  return (
    <div className="space-y-4">
      <div className="flex justify-end">
        <Button onClick={() => setDialog("new")}>Yönetici davet et</Button>
      </div>
      <Table>
        <TableHeader>
          <TableRow>
            <TableHead>E-posta</TableHead>
            <TableHead>Rol</TableHead>
            <TableHead>Durum</TableHead>
            <TableHead>Son giriş</TableHead>
            <TableHead className="text-right">İşlem</TableHead>
          </TableRow>
        </TableHeader>
        <TableBody>
          {data.map((a) => (
            <TableRow key={a.id}>
              <TableCell>{a.email}</TableCell>
              <TableCell>{adminRoleLabels[a.role] ?? a.role}</TableCell>
              <TableCell className="space-x-1">
                <Badge variant={a.active ? "default" : "secondary"}>
                  {a.active ? "Aktif" : "Pasif"}
                </Badge>
                {a.invited && <Badge variant="outline">Davet bekliyor</Badge>}
                {a.locked && <Badge variant="destructive">Kilitli</Badge>}
              </TableCell>
              <TableCell>
                {a.lastLoginAt ? formatDateTime(a.lastLoginAt) : "—"}
              </TableCell>
              <TableCell className="text-right">
                <Button
                  variant="outline"
                  size="sm"
                  onClick={() => setDialog(a)}
                >
                  Düzenle
                </Button>
              </TableCell>
            </TableRow>
          ))}
        </TableBody>
      </Table>

      <Dialog
        open={dialog !== null}
        onOpenChange={(open) => !open && setDialog(null)}
      >
        <DialogContent>
          <DialogHeader>
            <DialogTitle>
              {dialog === "new" ? "Yönetici davet et" : "Hesabı düzenle"}
            </DialogTitle>
            <DialogDescription>
              Bu işlemler denetim kaydına yazılır.
            </DialogDescription>
          </DialogHeader>
          {dialog === "new" && <InviteForm onDone={() => setDialog(null)} />}
          {dialog !== null && dialog !== "new" && (
            <EditForm
              key={dialog.id}
              account={dialog}
              onDone={() => setDialog(null)}
            />
          )}
        </DialogContent>
      </Dialog>
    </div>
  );
}

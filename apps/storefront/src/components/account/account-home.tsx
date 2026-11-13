"use client";

import { useState } from "react";
import { useMutation } from "@tanstack/react-query";
import { api, ApiError } from "@/lib/api";
import { useLogout, useMe } from "@/hooks/use-me";
import { Button } from "@/components/ui/button";

export function AccountHome() {
  const me = useMe().data;
  const logout = useLogout();
  const [info, setInfo] = useState<{
    kind: "ok" | "error";
    text: string;
  } | null>(null);
  const resend = useMutation({
    mutationFn: () => api("/auth/resend-verification", { method: "POST" }),
    onSuccess: () =>
      setInfo({ kind: "ok", text: "Doğrulama e-postası gönderildi." }),
    onError: (e) =>
      setInfo({
        kind: "error",
        text:
          e instanceof ApiError
            ? e.message
            : "Bağlantı hatası. Lütfen tekrar deneyin.",
      }),
  });
  if (!me) return null;

  return (
    <div className="max-w-lg space-y-4">
      <p className="text-lg">
        {me.firstName} {me.lastName}
      </p>
      <p className="text-muted-foreground">{me.email}</p>
      {me.emailVerified ? (
        <p className="text-sm text-green-700">E-posta adresiniz doğrulandı.</p>
      ) : (
        <div className="space-y-2 rounded-xl border border-amber-500/50 p-4 text-sm">
          <p>
            E-posta adresiniz henüz doğrulanmadı. Gelen kutunuzdaki bağlantıyla
            doğrulayın.
          </p>
          <Button
            variant="outline"
            disabled={resend.isPending}
            onClick={() => {
              setInfo(null);
              resend.mutate();
            }}
          >
            Doğrulama e-postasını yeniden gönder
          </Button>
          {info && (
            <p
              role={info.kind === "error" ? "alert" : "status"}
              className={
                info.kind === "error" ? "text-destructive" : "text-green-700"
              }
            >
              {info.text}
            </p>
          )}
        </div>
      )}
      <Button
        variant="outline"
        disabled={logout.isPending}
        onClick={() => logout.mutate()}
      >
        Çıkış yap
      </Button>
    </div>
  );
}

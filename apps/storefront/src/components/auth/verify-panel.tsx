"use client";

import { useState } from "react";
import Link from "next/link";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { api, ApiError } from "@/lib/api";
import { useHashToken } from "@/lib/hash-token";
import { Button } from "@/components/ui/button";

export function VerifyPanel() {
  const token = useHashToken();
  const queryClient = useQueryClient();
  const [error, setError] = useState<string | null>(null);
  const verify = useMutation({
    mutationFn: () =>
      api("/auth/verify-email", { method: "POST", body: { token } }),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ["me"] }),
    onError: (e) =>
      setError(
        e instanceof ApiError
          ? e.message
          : "Bağlantı hatası. Lütfen tekrar deneyin.",
      ),
  });

  if (token === undefined)
    return (
      <div className="h-24 animate-pulse rounded-xl bg-muted" aria-hidden />
    );
  if (verify.isSuccess) {
    return (
      <div className="space-y-3">
        <p role="status">E-posta adresiniz doğrulandı.</p>
        <Link href="/hesap" className="underline">
          Hesabıma git
        </Link>
      </div>
    );
  }
  if (token === null)
    return (
      <p role="alert" className="text-sm">
        Bağlantı eksik ya da bozuk. E-postanızdaki bağlantıyı tam olarak açın.
      </p>
    );
  return (
    <div className="space-y-3">
      <p>E-posta adresinizi doğrulamak için düğmeye basın.</p>
      {error && (
        <p role="alert" className="text-sm text-destructive">
          {error}
        </p>
      )}
      <Button
        className="h-11"
        disabled={verify.isPending}
        onClick={() => {
          setError(null);
          verify.mutate();
        }}
      >
        {verify.isPending ? "Doğrulanıyor..." : "E-postamı doğrula"}
      </Button>
    </div>
  );
}

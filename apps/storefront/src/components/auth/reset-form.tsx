"use client";

import { useState } from "react";
import Link from "next/link";
import { useMutation } from "@tanstack/react-query";
import { api, ApiError } from "@/lib/api";
import { useHashToken } from "@/lib/hash-token";
import { Field, inputClass } from "@/components/form-field";
import { Button } from "@/components/ui/button";

export function ResetForm() {
  const token = useHashToken();
  const [password, setPassword] = useState("");
  const [again, setAgain] = useState("");
  const [error, setError] = useState<string | null>(null);
  const reset = useMutation({
    mutationFn: () =>
      api("/auth/reset-password", {
        method: "POST",
        body: { token, password },
      }),
    onError: (e) =>
      setError(
        e instanceof ApiError
          ? e.message
          : "Bağlantı hatası. Lütfen tekrar deneyin.",
      ),
  });

  if (token === undefined)
    return (
      <div
        className="mx-auto h-40 max-w-sm animate-pulse rounded-xl bg-muted"
        aria-hidden
      />
    );
  if (reset.isSuccess) {
    return (
      <div className="mx-auto max-w-sm space-y-3">
        <p role="status">
          Şifreniz değişti. Güvenliğiniz için tüm oturumlarınız kapatıldı.
        </p>
        <Link href="/giris" className="underline">
          Giriş yap
        </Link>
      </div>
    );
  }
  if (token === null)
    return (
      <p role="alert" className="mx-auto max-w-sm text-sm">
        Bağlantı eksik ya da bozuk. E-postanızdaki bağlantıyı tam olarak açın ya
        da yeni bir sıfırlama isteyin.
      </p>
    );

  const mismatch = again !== "" && password !== again;
  return (
    <form
      className="mx-auto max-w-sm space-y-4"
      onSubmit={(e) => {
        e.preventDefault();
        setError(null);
        reset.mutate();
      }}
    >
      <Field id="password" label="Yeni şifre" hint="En az 10 karakter.">
        <input
          id="password"
          type="password"
          autoComplete="new-password"
          value={password}
          onChange={(e) => setPassword(e.target.value)}
          className={inputClass}
        />
      </Field>
      <Field
        id="again"
        label="Yeni şifre (tekrar)"
        error={mismatch ? "Şifreler uyuşmuyor." : undefined}
      >
        <input
          id="again"
          type="password"
          autoComplete="new-password"
          value={again}
          onChange={(e) => setAgain(e.target.value)}
          className={inputClass}
        />
      </Field>
      {error && (
        <p role="alert" className="text-sm text-destructive">
          {error}
        </p>
      )}
      <Button
        type="submit"
        className="h-11 w-full"
        disabled={reset.isPending || password.length < 10 || password !== again}
      >
        {reset.isPending ? "Kaydediliyor..." : "Şifreyi değiştir"}
      </Button>
    </form>
  );
}

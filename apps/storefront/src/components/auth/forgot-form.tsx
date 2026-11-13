"use client";

import { useState } from "react";
import { useMutation } from "@tanstack/react-query";
import { api, ApiError } from "@/lib/api";
import { Field, inputClass } from "@/components/form-field";
import { Button } from "@/components/ui/button";

export function ForgotForm() {
  const [email, setEmail] = useState("");
  const [error, setError] = useState<string | null>(null);
  const send = useMutation({
    mutationFn: () =>
      api("/auth/forgot-password", {
        method: "POST",
        body: { email: email.trim().toLowerCase() },
      }),
    onError: (e) =>
      setError(
        e instanceof ApiError
          ? e.message
          : "Bağlantı hatası. Lütfen tekrar deneyin.",
      ),
  });

  if (send.isSuccess) {
    return (
      <p
        role="status"
        className="mx-auto max-w-sm rounded-xl border p-4 text-sm"
      >
        Bu e-posta ile kayıtlı bir hesap varsa, şifre sıfırlama bağlantısı
        gönderildi. Lütfen gelen kutunuzu kontrol edin.
      </p>
    );
  }
  return (
    <form
      className="mx-auto max-w-sm space-y-4"
      onSubmit={(e) => {
        e.preventDefault();
        setError(null);
        send.mutate();
      }}
    >
      <Field id="email" label="E-posta">
        <input
          id="email"
          type="email"
          autoComplete="email"
          value={email}
          onChange={(e) => setEmail(e.target.value)}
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
        disabled={send.isPending || !email}
      >
        {send.isPending ? "Gönderiliyor..." : "Sıfırlama bağlantısı gönder"}
      </Button>
    </form>
  );
}

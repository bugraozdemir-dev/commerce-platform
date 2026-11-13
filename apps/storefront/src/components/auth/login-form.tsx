"use client";

import { useState } from "react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { api, ApiError } from "@/lib/api";
import { safeNext } from "@/lib/safe-next";
import { onAuthChanged } from "@/hooks/use-me";
import type { Customer } from "@/lib/types";
import { Field, inputClass } from "@/components/form-field";
import { Button } from "@/components/ui/button";

export function LoginForm({ next }: { next?: string }) {
  const router = useRouter();
  const queryClient = useQueryClient();
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [error, setError] = useState<string | null>(null);

  const login = useMutation({
    mutationFn: () =>
      api<Customer>("/auth/login", {
        method: "POST",
        body: { email: email.trim().toLowerCase(), password },
      }),
    onSuccess: async (me) => {
      await onAuthChanged(queryClient, me);
      router.push(safeNext(next));
    },
    onError: (e) =>
      setError(
        e instanceof ApiError && e.status === 401
          ? "E-posta veya şifre hatalı."
          : e instanceof ApiError
            ? e.message
            : "Bağlantı hatası. Lütfen tekrar deneyin.",
      ),
  });

  return (
    <form
      className="mx-auto max-w-sm space-y-4"
      onSubmit={(e) => {
        e.preventDefault();
        setError(null);
        login.mutate();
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
      <Field id="password" label="Şifre">
        <input
          id="password"
          type="password"
          autoComplete="current-password"
          value={password}
          onChange={(e) => setPassword(e.target.value)}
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
        disabled={login.isPending || !email || !password}
      >
        {login.isPending ? "Giriş yapılıyor..." : "Giriş yap"}
      </Button>
      <p className="flex justify-between text-sm">
        <Link href="/sifremi-unuttum" className="underline">
          Şifremi unuttum
        </Link>
        <Link
          href={next ? `/kayit?devam=${encodeURIComponent(next)}` : "/kayit"}
          className="underline"
        >
          Hesap oluştur
        </Link>
      </p>
    </form>
  );
}

"use client";

import { useState } from "react";
import { useMutation } from "@tanstack/react-query";
import { api, ApiError } from "@/lib/api";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";

export function ChangePasswordForm() {
  const [current, setCurrent] = useState("");
  const [next, setNext] = useState("");
  const [again, setAgain] = useState("");
  const [error, setError] = useState<string | null>(null);
  const [done, setDone] = useState(false);

  const mismatch = again !== "" && next !== again;
  const mutation = useMutation({
    mutationFn: () =>
      api("/auth/change-password", {
        method: "POST",
        body: { currentPassword: current, newPassword: next },
      }),
    onSuccess: () => {
      setDone(true);
      setError(null);
      setCurrent("");
      setNext("");
      setAgain("");
    },
    onError: (e) => {
      setDone(false);
      setError(
        e instanceof ApiError
          ? e.message
          : "Bağlantı hatası. Lütfen tekrar deneyin.",
      );
    },
  });

  return (
    <form
      className="max-w-md space-y-4"
      onSubmit={(e) => {
        e.preventDefault();
        setDone(false);
        mutation.mutate();
      }}
    >
      <div className="space-y-2">
        <Label htmlFor="pw-current">Mevcut şifre</Label>
        <Input
          id="pw-current"
          type="password"
          autoComplete="current-password"
          value={current}
          onChange={(e) => setCurrent(e.target.value)}
        />
      </div>
      <div className="space-y-2">
        <Label htmlFor="pw-new">Yeni şifre</Label>
        <Input
          id="pw-new"
          type="password"
          autoComplete="new-password"
          value={next}
          onChange={(e) => setNext(e.target.value)}
        />
        <p className="text-xs text-muted-foreground">
          En az 12 karakter. E-posta adresinizle aynı olamaz.
        </p>
      </div>
      <div className="space-y-2">
        <Label htmlFor="pw-again">Yeni şifre (tekrar)</Label>
        <Input
          id="pw-again"
          type="password"
          autoComplete="new-password"
          value={again}
          aria-invalid={mismatch}
          onChange={(e) => setAgain(e.target.value)}
        />
        {mismatch && (
          <p className="text-sm text-destructive">Şifreler uyuşmuyor.</p>
        )}
      </div>
      {done && (
        <p role="status" className="text-sm">
          Şifreniz değişti. Diğer cihazlardaki oturumlarınız kapatıldı.
        </p>
      )}
      {error && (
        <p role="alert" className="text-sm text-destructive">
          {error}
        </p>
      )}
      <Button
        type="submit"
        disabled={
          mutation.isPending || !current || next.length < 12 || next !== again
        }
      >
        {mutation.isPending ? "Kaydediliyor..." : "Şifreyi değiştir"}
      </Button>
    </form>
  );
}

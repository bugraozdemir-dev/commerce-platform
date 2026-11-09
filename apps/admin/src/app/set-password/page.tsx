"use client";

import { useEffect, useState, useSyncExternalStore } from "react";
import Link from "next/link";
import { useMutation } from "@tanstack/react-query";
import { api, ApiError } from "@/lib/api";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";

// Token adres çubuğundan silindikten sonra da bu sekmede okunabilsin diye bellekte tutulur (tek kullanımlık, sekme kapanınca gider).
let captured: string | null = null;

function readToken(): string | null {
  const match = /(?:^#|&)token=([A-Za-z0-9_-]+)/.exec(window.location.hash);
  if (match) captured = match[1];
  return captured;
}

const subscribe = () => () => {}; // hash dinlenmez: bağlantı sayfa yüklenirken bir kez okunur
const readServerToken = (): string | null | undefined => undefined; // sunucuda ve hidrasyonda "yükleniyor"

export default function SetPasswordPage() {
  const token = useSyncExternalStore<string | null | undefined>(
    subscribe,
    readToken,
    readServerToken,
  );
  const [password, setPassword] = useState("");
  const [again, setAgain] = useState("");
  const [error, setError] = useState<string | null>(null);
  const [done, setDone] = useState(false);

  useEffect(() => {
    // Dış sistemi (tarayıcı geçmişi) günceller, React state'i değil: token adres çubuğunda ve geçmişte kalmasın.
    if (token && window.location.hash)
      window.history.replaceState(null, "", window.location.pathname);
  }, [token]);

  const mutation = useMutation({
    mutationFn: () =>
      api("/auth/set-password", { method: "POST", body: { token, password } }),
    onSuccess: () => setDone(true),
    onError: (e) =>
      setError(
        e instanceof ApiError
          ? e.message
          : "Bağlantı hatası. Lütfen tekrar deneyin.",
      ),
  });

  const mismatch = again !== "" && password !== again;

  return (
    <main className="mx-auto flex min-h-screen max-w-md flex-col justify-center gap-6 p-6">
      <h1 className="text-2xl font-semibold">Şifre belirle</h1>
      {token === undefined ? (
        <p className="text-muted-foreground">Yükleniyor...</p>
      ) : done ? (
        <div className="space-y-3">
          <p role="status">Şifreniz belirlendi. Şimdi giriş yapabilirsiniz.</p>
          <Link href="/login" className="underline">
            Girişe git
          </Link>
        </div>
      ) : token === null ? (
        <p role="alert" className="text-sm">
          Bağlantı eksik ya da bozuk. E-postanızdaki bağlantıyı tam olarak açın
          ya da yöneticinizden yeni bağlantı isteyin.
        </p>
      ) : (
        <form
          className="space-y-4"
          onSubmit={(e) => {
            e.preventDefault();
            setError(null);
            mutation.mutate();
          }}
        >
          <div className="space-y-2">
            <Label htmlFor="sp-pw">Yeni şifre</Label>
            <Input
              id="sp-pw"
              type="password"
              autoComplete="new-password"
              value={password}
              onChange={(e) => setPassword(e.target.value)}
            />
            <p className="text-xs text-muted-foreground">
              En az 12 karakter. E-posta adresinizle aynı olamaz.
            </p>
          </div>
          <div className="space-y-2">
            <Label htmlFor="sp-again">Şifre (tekrar)</Label>
            <Input
              id="sp-again"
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
          {error && (
            <p role="alert" className="text-sm text-destructive">
              {error}
            </p>
          )}
          <Button
            type="submit"
            className="w-full"
            disabled={
              mutation.isPending || password.length < 12 || password !== again
            }
          >
            {mutation.isPending ? "Kaydediliyor..." : "Şifreyi belirle"}
          </Button>
        </form>
      )}
    </main>
  );
}

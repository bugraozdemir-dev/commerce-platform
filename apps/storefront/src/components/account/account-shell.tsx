"use client";

import Link from "next/link";
import { useMe } from "@/hooks/use-me";

const links = [
  { href: "/hesap", label: "Genel" },
  { href: "/hesap/siparisler", label: "Siparişlerim" },
  { href: "/hesap/adresler", label: "Adreslerim" },
  { href: "/hesap/uyelikler", label: "Üyelikler" },
];

/** Giriş gerektiren sayfaların çerçevesi. Misafire giriş bağlantısı gösterir (girişten sonra aynı sayfaya döner). */
export function AccountShell({
  title,
  next,
  children,
}: {
  title: string;
  next: string;
  children: React.ReactNode;
}) {
  const me = useMe();
  if (me.isPending)
    return (
      <div className="h-48 animate-pulse rounded-xl bg-muted" aria-hidden />
    );
  if (!me.data) {
    return (
      <p role="alert" className="rounded-xl border p-6">
        Bu sayfa için giriş yapmalısınız.{" "}
        <Link
          href={`/giris?devam=${encodeURIComponent(next)}`}
          className="underline"
        >
          Giriş yap
        </Link>
      </p>
    );
  }
  return (
    <div className="space-y-6">
      <nav aria-label="Hesap" className="flex gap-1 overflow-x-auto border-b">
        {links.map((l) => (
          <Link
            key={l.href}
            href={l.href}
            aria-current={l.href === next ? "page" : undefined}
            className={`whitespace-nowrap px-3 py-2 text-sm ${l.href === next ? "border-b-2 border-primary font-semibold" : "hover:bg-muted"}`}
          >
            {l.label}
          </Link>
        ))}
      </nav>
      <h1 className="text-2xl font-semibold">{title}</h1>
      {children}
    </div>
  );
}

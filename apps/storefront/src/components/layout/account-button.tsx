"use client";

import Link from "next/link";
import { User } from "lucide-react";
import { useMe } from "@/hooks/use-me";

export function AccountButton() {
  const { data } = useMe();
  return (
    <Link
      href={data ? "/hesap" : "/giris"}
      aria-label={data ? "Hesabım" : "Giriş yap"}
      className="inline-flex h-10 items-center gap-1.5 rounded-full px-3 text-sm hover:bg-muted"
    >
      <User className="size-5" />
      <span className="hidden sm:inline">{data ? "Hesabım" : "Giriş yap"}</span>
    </Link>
  );
}

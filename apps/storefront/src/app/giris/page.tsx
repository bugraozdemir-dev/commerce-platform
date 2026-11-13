import type { Metadata } from "next";
import { Suspense } from "react";
import { LoginForm } from "@/components/auth/login-form";

export const metadata: Metadata = {
  title: "Giriş yap",
  robots: { index: false },
};
type SP = Promise<Record<string, string | string[] | undefined>>;

async function Content({ searchParams }: { searchParams: SP }) {
  const sp = await searchParams;
  const next = Array.isArray(sp.devam) ? sp.devam[0] : sp.devam;
  return <LoginForm next={next} />;
}

export default function LoginPage({ searchParams }: { searchParams: SP }) {
  return (
    <div className="space-y-6">
      <h1 className="text-center text-2xl font-semibold">Giriş yap</h1>
      <Suspense fallback={null}>
        <Content searchParams={searchParams} />
      </Suspense>
    </div>
  );
}

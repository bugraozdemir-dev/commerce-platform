import type { Metadata } from "next";
import { Suspense } from "react";
import { RegisterForm } from "@/components/auth/register-form";

export const metadata: Metadata = {
  title: "Hesap oluştur",
  robots: { index: false },
};
type SP = Promise<Record<string, string | string[] | undefined>>;

async function Content({ searchParams }: { searchParams: SP }) {
  const sp = await searchParams;
  const next = Array.isArray(sp.devam) ? sp.devam[0] : sp.devam;
  return <RegisterForm next={next} />;
}

export default function RegisterPage({ searchParams }: { searchParams: SP }) {
  return (
    <div className="space-y-6">
      <h1 className="text-center text-2xl font-semibold">Hesap oluştur</h1>
      <Suspense fallback={null}>
        <Content searchParams={searchParams} />
      </Suspense>
    </div>
  );
}

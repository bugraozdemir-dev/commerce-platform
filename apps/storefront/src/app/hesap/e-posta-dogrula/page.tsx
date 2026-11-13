import type { Metadata } from "next";
import { VerifyPanel } from "@/components/auth/verify-panel";

export const metadata: Metadata = {
  title: "E-posta doğrulama",
  robots: { index: false },
  referrer: "no-referrer",
};

export default function VerifyPage() {
  return (
    <div className="mx-auto max-w-sm space-y-6">
      <h1 className="text-2xl font-semibold">E-posta doğrulama</h1>
      <VerifyPanel />
    </div>
  );
}

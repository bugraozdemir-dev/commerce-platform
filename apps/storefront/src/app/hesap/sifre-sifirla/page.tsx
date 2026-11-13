import type { Metadata } from "next";
import { ResetForm } from "@/components/auth/reset-form";

export const metadata: Metadata = {
  title: "Şifre sıfırla",
  robots: { index: false },
  referrer: "no-referrer",
};

export default function ResetPage() {
  return (
    <div className="space-y-6">
      <h1 className="text-center text-2xl font-semibold">Yeni şifre belirle</h1>
      <ResetForm />
    </div>
  );
}

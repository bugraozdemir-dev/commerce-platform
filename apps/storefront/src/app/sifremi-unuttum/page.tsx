import type { Metadata } from "next";
import { ForgotForm } from "@/components/auth/forgot-form";

export const metadata: Metadata = {
  title: "Şifremi unuttum",
  robots: { index: false },
};

export default function ForgotPage() {
  return (
    <div className="space-y-6">
      <h1 className="text-center text-2xl font-semibold">Şifremi unuttum</h1>
      <ForgotForm />
    </div>
  );
}

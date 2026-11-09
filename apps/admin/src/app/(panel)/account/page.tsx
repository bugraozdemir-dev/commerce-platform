import { ChangePasswordForm } from "@/components/account/change-password-form";

export const metadata = { title: "Hesabım" };

export default function AccountPage() {
  return (
    <div className="space-y-4">
      <h1 className="text-2xl font-semibold">Hesabım</h1>
      <h2 className="text-lg font-semibold">Şifre değiştir</h2>
      <ChangePasswordForm />
    </div>
  );
}

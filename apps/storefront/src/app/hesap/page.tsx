import type { Metadata } from "next";
import { AccountHome } from "@/components/account/account-home";
import { AccountShell } from "@/components/account/account-shell";

export const metadata: Metadata = {
  title: "Hesabım",
  robots: { index: false },
};

export default function AccountPage() {
  return (
    <AccountShell title="Hesabım" next="/hesap">
      <AccountHome />
    </AccountShell>
  );
}

import type { Metadata } from "next";
import { AccountShell } from "@/components/account/account-shell";
import { MembershipsPanel } from "@/components/account/memberships-panel";

export const metadata: Metadata = {
  title: "Üyelikler",
  robots: { index: false },
};

export default function MembershipsPage() {
  return (
    <AccountShell title="Üyelikler" next="/hesap/uyelikler">
      <MembershipsPanel />
    </AccountShell>
  );
}

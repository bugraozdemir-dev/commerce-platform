import type { Metadata } from "next";
import { AccountShell } from "@/components/account/account-shell";
import { AddressManager } from "@/components/account/address-manager";

export const metadata: Metadata = {
  title: "Adreslerim",
  robots: { index: false },
};

export default function AddressesPage() {
  return (
    <AccountShell title="Adreslerim" next="/hesap/adresler">
      <AddressManager />
    </AccountShell>
  );
}

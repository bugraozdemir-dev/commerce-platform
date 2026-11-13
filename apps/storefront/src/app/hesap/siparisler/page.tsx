import type { Metadata } from "next";
import { AccountShell } from "@/components/account/account-shell";
import { OrderList } from "@/components/account/order-list";

export const metadata: Metadata = {
  title: "Siparişlerim",
  robots: { index: false },
};

export default function MyOrdersPage() {
  return (
    <AccountShell title="Siparişlerim" next="/hesap/siparisler">
      <OrderList />
    </AccountShell>
  );
}

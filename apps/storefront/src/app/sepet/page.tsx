import type { Metadata } from "next";
import { CartView } from "@/components/cart/cart-view";

export const metadata: Metadata = {
  title: "Sepetim",
  robots: { index: false },
};

export default function CartPage() {
  return (
    <div className="space-y-4">
      <h1 className="text-2xl font-semibold">Sepetim</h1>
      <CartView />
    </div>
  );
}

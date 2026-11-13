import type { Metadata } from "next";
import { Suspense } from "react";
import { OrderStatus } from "@/components/order/order-status";

export const metadata: Metadata = {
  title: "Siparişim",
  robots: { index: false },
};

async function Content({ params }: { params: Promise<{ number: string }> }) {
  const { number } = await params;
  return <OrderStatus number={number} mode="customer" />;
}

export default function MyOrderPage({
  params,
}: {
  params: Promise<{ number: string }>;
}) {
  return (
    <Suspense
      fallback={
        <div className="h-48 animate-pulse rounded-xl bg-muted" aria-hidden />
      }
    >
      <Content params={params} />
    </Suspense>
  );
}

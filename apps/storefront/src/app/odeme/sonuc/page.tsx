import type { Metadata } from "next";
import { Suspense } from "react";
import { OrderStatus } from "@/components/order/order-status";

export const metadata: Metadata = {
  title: "Ödeme sonucu",
  robots: { index: false },
  referrer: "no-referrer",
};

async function Content({
  searchParams,
}: {
  searchParams: Promise<Record<string, string | string[] | undefined>>;
}) {
  const sp = await searchParams;
  const raw = Array.isArray(sp.order) ? sp.order[0] : sp.order;
  if (!raw || !/^[A-Z]{2,5}-\d{4}-\d{6,}$/.test(raw)) {
    return (
      <p role="alert" className="rounded-xl border p-6">
        Sipariş numarası bulunamadı. E-postanızdaki bağlantıyı kullanın.
      </p>
    );
  }
  return <OrderStatus number={raw} mode="auto" />;
}

export default function PaymentResultPage({
  searchParams,
}: {
  searchParams: Promise<Record<string, string | string[] | undefined>>;
}) {
  return (
    <Suspense
      fallback={
        <div className="h-48 animate-pulse rounded-xl bg-muted" aria-hidden />
      }
    >
      <Content searchParams={searchParams} />
    </Suspense>
  );
}

import { Suspense } from "react";
import Link from "next/link";
import { OrderDetail } from "@/components/orders/order-detail";

export const metadata = { title: "Sipariş" };

export default function OrderPage({
   params,
}: {
   params: Promise<{ number: string }>;
}) {
   return (
      <div className="space-y-4">
         <Link
            href="/orders"
            className="text-sm text-muted-foreground hover:underline"
         >
            ← Siparişler
         </Link>
         <Suspense
            fallback={<p className="text-muted-foreground">Yükleniyor...</p>}
         >
            <DetailLoader params={params} />
         </Suspense>
      </div>
   );
}

// params'a Suspense içinde dokunuyoruz (ürün sayfasındaki aynı kural).
async function DetailLoader({
   params,
}: {
   params: Promise<{ number: string }>;
}) {
   const { number } = await params;
   return <OrderDetail number={number} />;
}

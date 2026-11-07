import { OrderList } from "@/components/orders/order-list";

export const metadata = { title: "Siparişler" };

export default function OrdersPage() {
   return (
      <div className="space-y-4">
         <h1 className="text-2xl font-semibold">Siparişler</h1>
         <OrderList />
      </div>
   );
}

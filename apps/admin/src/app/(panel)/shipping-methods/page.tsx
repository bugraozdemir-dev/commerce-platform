import { ShippingManager } from "@/components/shipping/shipping-manager";

export const metadata = { title: "Kargo yöntemleri" };

export default function ShippingMethodsPage() {
   return (
      <div className="space-y-4">
         <h1 className="text-2xl font-semibold">Kargo yöntemleri</h1>
         <ShippingManager />
      </div>
   );
}

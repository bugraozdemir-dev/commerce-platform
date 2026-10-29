import { WarehouseManager } from "@/components/warehouses/warehouse-manager";

export const metadata = { title: "Depolar" };

export default function WarehousesPage() {
   return (
      <div className="space-y-4">
         <h1 className="text-2xl font-semibold">Depolar</h1>
         <WarehouseManager />
      </div>
   );
}

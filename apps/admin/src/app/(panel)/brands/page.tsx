import { BrandManager } from "@/components/brands/brand-manager";

export const metadata = { title: "Markalar" };

export default function BrandsPage() {
   return (
      <div className="space-y-4">
         <h1 className="text-2xl font-semibold">Markalar</h1>
         <BrandManager />
      </div>
   );
}

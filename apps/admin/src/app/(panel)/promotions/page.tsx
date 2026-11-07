import { PromotionManager } from "@/components/promotions/promotion-manager";

export const metadata = { title: "Kampanyalar" };

export default function PromotionsPage() {
  return (
    <div className="space-y-4">
      <h1 className="text-2xl font-semibold">Kampanyalar</h1>
      <PromotionManager />
    </div>
  );
}

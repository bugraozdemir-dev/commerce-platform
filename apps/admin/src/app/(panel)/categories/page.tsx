import { CategoryManager } from "@/components/categories/category-manager";

export const metadata = { title: "Kategoriler" };

export default function CategoriesPage() {
   return (
      <div className="space-y-4">
         <h1 className="text-2xl font-semibold">Kategoriler</h1>
         <CategoryManager />
      </div>
   );
}

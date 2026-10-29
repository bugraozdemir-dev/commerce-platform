import { ProductList } from "@/components/products/product-list";

export const metadata = { title: "Ürünler" };

export default function ProductsPage() {
   return (
      <div className="space-y-4">
         <h1 className="text-2xl font-semibold">Ürünler</h1>
         <ProductList />
      </div>
   );
}

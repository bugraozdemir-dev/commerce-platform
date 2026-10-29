import { ProductForm } from "@/components/products/product-form";

export const metadata = { title: "Yeni ürün" };

export default function NewProductPage() {
   return (
      <div className="space-y-4">
         <h1 className="text-2xl font-semibold">Yeni ürün</h1>
         <p className="text-sm text-muted-foreground">
            Ürün taslak olarak oluşturulur; yayınlama ayrı bir adımdır.
         </p>
         <ProductForm />
      </div>
   );
}

import { Suspense } from "react";
import Link from "next/link";
import { ProductEditor } from "@/components/products/product-editor";

export const metadata = { title: "Ürün düzenle" };

export default function ProductPage({
   params,
}: {
   params: Promise<{ id: string }>;
}) {
   return (
      <div className="space-y-4">
         <Link
            href="/products"
            className="text-sm text-muted-foreground hover:underline"
         >
            ← Ürünler
         </Link>
         <h1 className="text-2xl font-semibold">Ürün düzenle</h1>
         <Suspense
            fallback={<p className="text-muted-foreground">Yükleniyor...</p>}
         >
            <EditorLoader params={params} />
         </Suspense>
      </div>
   );
}

// params'a Suspense içinde dokunuyoruz (daha önce veri çekmede gördüğümüz aynı kural).
async function EditorLoader({ params }: { params: Promise<{ id: string }> }) {
   const { id } = await params;
   return <ProductEditor id={id} />;
}

import { Suspense } from "react";
import { redirect } from "next/navigation";
import { getMe } from "@/lib/session";
import { LogoutButton } from "@/components/logout-button";
import Link from "next/link";
import { Providers } from "@/components/providers";

const roleLabels: Record<string, string> = {
   OWNER: "Sahip",
   CATALOG_MANAGER: "Katalog yöneticisi",
   ORDER_MANAGER: "Sipariş yöneticisi",
   SUPPORT: "Destek",
};

// Dışarıdaki kısım veriye dokunmaz; kullanıcıya özel her şey Suspense'in içinde render edilir.
export default function PanelLayout({
   children,
}: {
   children: React.ReactNode;
}) {
   return (
      <Suspense
         fallback={
            <div className="p-6 text-sm text-muted-foreground">
               Yükleniyor...
            </div>
         }
      >
         <AuthenticatedShell>{children}</AuthenticatedShell>
      </Suspense>
   );
}

async function AuthenticatedShell({ children }: { children: React.ReactNode }) {
   const me = await getMe();
   if (!me) redirect("/login");

   return (
      <Providers>
         <div className="min-h-screen">
            <header className="flex items-center justify-between border-b px-6 py-3">
               <div className="flex items-center gap-6">
                  <span className="font-semibold">Yönetim paneli</span>
                  <nav className="flex items-center gap-4 text-sm">
                     <Link href="/" className="hover:underline">
                        Panel
                     </Link>
                     <Link href="/warehouses" className="hover:underline">
                        Depolar
                     </Link>
                     <Link href="/products" className="hover:underline">
                        Ürünler
                     </Link>
                     <Link href="/categories" className="hover:underline">
                        Kategoriler
                     </Link>
                     <Link href="/brands" className="hover:underline">
                        Markalar
                     </Link>
                  </nav>
               </div>
               <div className="flex items-center gap-4">
                  <span className="text-sm text-muted-foreground">
                     {me.email} · {roleLabels[me.role] ?? me.role}
                  </span>
                  <LogoutButton />
               </div>
            </header>
            <main className="p-6">{children}</main>
         </div>
      </Providers>
   );
}

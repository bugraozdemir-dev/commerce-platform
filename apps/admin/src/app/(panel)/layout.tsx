import { Suspense } from "react";
import Link from "next/link";
import { redirect } from "next/navigation";
import { getMe } from "@/lib/session";
import { LogoutButton } from "@/components/logout-button";
import { Providers } from "@/components/providers";

const roleLabels: Record<string, string> = {
   OWNER: "Sahip",
   CATALOG_MANAGER: "Katalog yöneticisi",
   ORDER_MANAGER: "Sipariş yöneticisi",
   SUPPORT: "Destek",
};

const CATALOG = ["OWNER", "CATALOG_MANAGER"];

// Menü yalnızca kolaylık içindir; asıl yetki denetimi backend'dedir (yetkisiz uç 403 döner).
const NAV: { href: string; label: string; roles?: string[] }[] = [
   { href: "/", label: "Panel" },
   {
      href: "/orders",
      label: "Siparişler",
      roles: ["OWNER", "ORDER_MANAGER", "SUPPORT"],
   },
   {
      href: "/payments/review",
      label: "Ödeme incelemesi",
      roles: ["OWNER", "ORDER_MANAGER"],
   },
   { href: "/products", label: "Ürünler", roles: CATALOG },
   { href: "/brands", label: "Markalar", roles: CATALOG },
   { href: "/categories", label: "Kategoriler", roles: CATALOG },
   { href: "/warehouses", label: "Depolar", roles: CATALOG },
   {
      href: "/memberships",
      label: "Üyelik başvuruları",
      roles: ["OWNER", "SUPPORT"],
   },
   { href: "/customer-groups", label: "Müşteri grupları", roles: ["OWNER"] },
   {
      href: "/shipping-methods",
      label: "Kargo yöntemleri",
      roles: ["OWNER", "ORDER_MANAGER"],
   },
   {
      href: "/promotions",
      label: "Kampanyalar",
      roles: ["OWNER", "CATALOG_MANAGER"],
   },
   { href: "/sandbox", label: "Sandbox (geliştirme)", roles: ["OWNER"] },
];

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
            <header className="flex flex-wrap items-center justify-between gap-2 border-b px-6 py-3">
               <div className="flex flex-wrap items-center gap-x-6 gap-y-1">
                  <span className="font-semibold">Yönetim paneli</span>
                  <nav className="flex flex-wrap items-center gap-x-4 gap-y-1 text-sm">
                     {NAV.filter(
                        (item) => !item.roles || item.roles.includes(me.role),
                     ).map((item) => (
                        <Link
                           key={item.href}
                           href={item.href}
                           className="hover:underline"
                        >
                           {item.label}
                        </Link>
                     ))}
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

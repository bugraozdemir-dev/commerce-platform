import { Suspense } from "react";
import { getMe } from "@/lib/session";

export default function DashboardPage() {
   return (
      <div className="space-y-2">
         <h1 className="text-2xl font-semibold">Hoş geldiniz</h1>
         <Suspense
            fallback={<p className="text-muted-foreground">Yükleniyor...</p>}
         >
            <SignedInAs />
         </Suspense>
      </div>
   );
}

// Veriye dokunan kısım ayrı bir async bileşen: Suspense sayesinde iskelet hemen görünür.
async function SignedInAs() {
   const me = await getMe();
   return (
      <p className="text-muted-foreground">
         {me?.email} olarak giriş yaptınız.
      </p>
   );
}

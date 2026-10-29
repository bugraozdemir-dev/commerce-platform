"use client";

import { useState } from "react";
import { useRouter } from "next/navigation";
import { api } from "@/lib/api";
import { Button } from "@/components/ui/button";
import { useQueryClient } from "@tanstack/react-query";

export function LogoutButton() {
   const router = useRouter();
   const queryClient = useQueryClient();
   const [busy, setBusy] = useState(false);

   async function logout() {
      setBusy(true);
      try {
         await api("/auth/logout", { method: "POST" });
      } finally {
         queryClient.clear();
         // İstek başarısız olsa bile kullanıcıyı giriş sayfasına götür.
         setBusy(false);
         router.replace("/login");
         router.refresh();
      }
   }

   return (
      <Button variant="outline" size="sm" onClick={logout} disabled={busy}>
         {busy ? "Çıkış yapılıyor..." : "Çıkış"}
      </Button>
   );
}

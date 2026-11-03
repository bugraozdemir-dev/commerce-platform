"use client";

import { useEffect, useState } from "react";
import { apiBlob, ApiError } from "@/lib/api";
import { buttonVariants } from "@/components/ui/button";

type ViewState =
   | { status: "loading" }
   | { status: "error"; message: string }
   | { status: "ready"; url: string; type: string };

export function DocumentViewer({ membershipId }: { membershipId: string }) {
   const [state, setState] = useState<ViewState>({ status: "loading" });

   useEffect(() => {
      let url: string | null = null;
      let cancelled = false;
      apiBlob(`/group-memberships/${membershipId}/document`)
         .then(({ blob, contentType }) => {
            if (cancelled) return;
            url = URL.createObjectURL(blob);
            setState({ status: "ready", url, type: contentType });
         })
         .catch((e) => {
            if (!cancelled)
               setState({
                  status: "error",
                  message:
                     e instanceof ApiError ? e.message : "Belge yüklenemedi.",
               });
         });
      return () => {
         cancelled = true;
         if (url) URL.revokeObjectURL(url); // pencere kapanınca bellekteki belge bağlantısı bırakılır
      };
   }, [membershipId]);

   if (state.status === "loading")
      return <p className="text-muted-foreground">Belge yükleniyor...</p>;
   if (state.status === "error") {
      return (
         <p role="alert" className="text-destructive">
            {state.message}
         </p>
      );
   }

   return (
      <div className="space-y-3">
         {state.type.startsWith("image/") ? (
            // eslint-disable-next-line @next/next/no-img-element
            <img
               src={state.url}
               alt="Başvuru belgesi"
               className="mx-auto max-h-[60vh] rounded border"
            />
         ) : (
            <div className="space-y-3 rounded-md border p-4 text-sm">
               <p>
                  PDF belgesi güvenlik nedeniyle bu pencerede değil, yeni
                  sekmede açılır.
               </p>
               <a
                  href={state.url}
                  target="_blank"
                  rel="noopener noreferrer"
                  className={buttonVariants({ variant: "outline" })}
               >
                  PDF&apos;yi yeni sekmede aç
               </a>
            </div>
         )}
         <p className="text-xs text-muted-foreground">
            Belge karar verildiğinde sistemden silinir. Her görüntüleme denetim
            kaydına yazılır.
         </p>
      </div>
   );
}

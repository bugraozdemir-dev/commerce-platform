"use client";

import { useState } from "react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";

export function Providers({ children }: { children: React.ReactNode }) {
   // useState: istemci bileşen yeniden render olsa da aynı QueryClient korunsun.
   const [client] = useState(
      () =>
         new QueryClient({
            // retry kapalı: 401/403/409 gibi hatalar tekrar denemekle düzelmez.
            defaultOptions: {
               queries: { retry: false, refetchOnWindowFocus: false },
            },
         }),
   );
   return <QueryClientProvider client={client}>{children}</QueryClientProvider>;
}

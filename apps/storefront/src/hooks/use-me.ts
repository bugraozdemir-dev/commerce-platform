"use client";

import {
  type QueryClient,
  useMutation,
  useQuery,
  useQueryClient,
} from "@tanstack/react-query";
import { useRouter } from "next/navigation";
import { api, ApiError, refreshCsrf } from "@/lib/api";
import type { Customer } from "@/lib/types";

export function useMe() {
  return useQuery({
    queryKey: ["me"],
    queryFn: async (): Promise<Customer | null> => {
      try {
        return await api<Customer>("/me");
      } catch (e) {
        if (e instanceof ApiError && (e.status === 401 || e.status === 403))
          return null; // misafir
        throw e;
      }
    },
    staleTime: 60_000,
  });
}

/** Oturum değişti (giriş/kayıt/çıkış): CSRF yenilenir, oturuma bağlı önbellek temizlenir, sepet tazelenir (misafir sepeti girişte backend'de birleşir). */
export async function onAuthChanged(
  queryClient: QueryClient,
  me: Customer | null,
) {
  await refreshCsrf();
  queryClient.setQueryData(["me"], me);
  for (const key of [
    "addresses",
    "my-orders",
    "order",
    "quote",
    "memberships",
    "groups",
  ])
    queryClient.removeQueries({ queryKey: [key] });
  await queryClient.invalidateQueries({ queryKey: ["cart"] });
}

export function useLogout() {
  const queryClient = useQueryClient();
  const router = useRouter();
  return useMutation({
    mutationFn: () => api("/auth/logout", { method: "POST" }),
    onSuccess: async () => {
      await onAuthChanged(queryClient, null);
      router.push("/");
    },
  });
}

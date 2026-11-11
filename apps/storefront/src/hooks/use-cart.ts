"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";
import type { Cart } from "@/lib/types";

export function useCart() {
  return useQuery({ queryKey: ["cart"], queryFn: () => api<Cart>("/cart") });
}

export function useAddToCart() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (v: { variantId: string; quantity: number }) =>
      api<Cart>("/cart/items", { method: "POST", body: v }),
    onSuccess: (cart) => queryClient.setQueryData(["cart"], cart),
  });
}

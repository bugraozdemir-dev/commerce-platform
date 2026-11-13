"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";
import type { Cart } from "@/lib/types";

export function useCart() {
  return useQuery({ queryKey: ["cart"], queryFn: () => api<Cart>("/cart") });
}

function useCartMutation<V>(fn: (v: V) => Promise<Cart>) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: fn,
    onSuccess: (cart) => {
      queryClient.setQueryData(["cart"], cart);
      queryClient.invalidateQueries({ queryKey: ["quote"] });
    },
  });
}

export const useAddToCart = () =>
  useCartMutation((v: { variantId: string; quantity: number }) =>
    api<Cart>("/cart/items", { method: "POST", body: v }),
  );

export const useSetQuantity = () =>
  useCartMutation((v: { variantId: string; quantity: number }) =>
    api<Cart>(`/cart/items/${v.variantId}`, {
      method: "PUT",
      body: { quantity: v.quantity },
    }),
  );

export const useRemoveFromCart = () =>
  useCartMutation((variantId: string) =>
    api<Cart>(`/cart/items/${variantId}`, { method: "DELETE" }),
  );

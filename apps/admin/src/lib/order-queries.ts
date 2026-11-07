import type { QueryClient } from "@tanstack/react-query";

// Bir sipariş işleminden sonra ilgili tüm sorguları tazeler.
export function invalidateOrder(queryClient: QueryClient, number: string) {
   queryClient.invalidateQueries({ queryKey: ["order", number] });
   queryClient.invalidateQueries({ queryKey: ["order-refunds", number] });
   queryClient.invalidateQueries({ queryKey: ["order-payments", number] });
   queryClient.invalidateQueries({ queryKey: ["orders"] });
   queryClient.invalidateQueries({ queryKey: ["payment-review"] });
}

import type { QueryClient } from "@tanstack/react-query";

// Bir sipariş işleminden sonra ilgili tüm sorguları tazeler.
export function invalidateOrder(queryClient: QueryClient, number: string) {
  queryClient.invalidateQueries({ queryKey: ["order", number] });
  queryClient.invalidateQueries({ queryKey: ["order-refunds", number] });
  queryClient.invalidateQueries({ queryKey: ["order-payments", number] });
  queryClient.invalidateQueries({ queryKey: ["orders"] });
  queryClient.invalidateQueries({ queryKey: ["payment-review"] });
  queryClient.invalidateQueries({ queryKey: ["order-shipments", number] });
  queryClient.invalidateQueries({ queryKey: ["order-shippable", number] });
}

// Sandbox araçları gibi sipariş/ödeme/iade sorgularını topluca tazeleyen işlemler için.
export function invalidateAllOrders(queryClient: QueryClient) {
  for (const key of [
    "orders",
    "order",
    "order-payments",
    "order-refunds",
    "payment-review",
    "sandbox",
    "order-shipments",
    "order-shippable",
    "sandbox-shipping",
  ]) {
    queryClient.invalidateQueries({ queryKey: [key] });
  }
}

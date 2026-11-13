import type { PaymentViewData } from "@/lib/types";

/** redirect: gerçek sağlayıcı sayfası. sandbox: ".invalid" adres (gerçek değil) — yönlendirme yapılmaz. none: yönlendirilecek adres yok. */
export function paymentTarget(
  p: PaymentViewData,
): { kind: "redirect"; url: string } | { kind: "sandbox" } | { kind: "none" } {
  if (!p.redirectUrl) return { kind: "none" };
  try {
    return new URL(p.redirectUrl).hostname.endsWith(".invalid")
      ? { kind: "sandbox" }
      : { kind: "redirect", url: p.redirectUrl };
  } catch {
    return { kind: "none" };
  }
}

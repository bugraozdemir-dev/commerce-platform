// Girişten sonra dönülecek adres yalnızca site içi bir yol olabilir (açık yönlendirme koruması).
export function safeNext(
  value: string | undefined,
  fallback = "/hesap",
): string {
  return value &&
    value.startsWith("/") &&
    !value.startsWith("//") &&
    !value.includes("\\")
    ? value
    : fallback;
}

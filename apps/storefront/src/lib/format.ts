// Tarayıcı/sunucu ICU farkı (hidrasyon uyuşmazlığı) olmasın diye deterministik biçimleme: 19990 -> "199,90 TL"
export function formatMinor(minor: number, currency = "TRY"): string {
  const abs = Math.abs(minor);
  const lira = String(Math.floor(abs / 100)).replace(
    /\B(?=(\d{3})+(?!\d))/g,
    ".",
  );
  const kurus = String(abs % 100).padStart(2, "0");
  return `${minor < 0 ? "-" : ""}${lira},${kurus} ${currency === "TRY" ? "TL" : currency}`;
}

export function discountPercent(
  priceMinor: number,
  compareAtMinor: number | null,
): number | null {
  if (!compareAtMinor || compareAtMinor <= priceMinor) return null;
  return Math.round((1 - priceMinor / compareAtMinor) * 100);
}

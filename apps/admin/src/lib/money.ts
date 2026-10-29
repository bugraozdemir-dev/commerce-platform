// "199,90" veya "199.90" -> 19990 (kuruş). Geçersizse null.
// Ondalık sayı (float) kullanmıyoruz: yazıyı parçalayıp tam sayıyla hesaplıyoruz.
// Binlik ayırıcı ("1.299,90") kabul edilmez, belirsiz olduğu için.
export function parseLiraToMinor(input: string): number | null {
   const m = /^(\d{1,9})(?:[.,](\d{1,2}))?$/.exec(input.trim());
   if (!m) return null;
   return Number(m[1]) * 100 + Number((m[2] ?? "").padEnd(2, "0"));
}

// Yalnızca gösterim için (hesap için kullanılmaz).
export function formatMinor(minor: number): string {
   return new Intl.NumberFormat("tr-TR", {
      style: "currency",
      currency: "TRY",
   }).format(minor / 100);
}

// 19990 -> "199,90", 20000 -> "200". Yalnızca tam sayı bölme/mod; ondalık sayı (float) yok.
export function minorToLiraInput(minor: number): string {
   const lira = Math.floor(minor / 100);
   const kurus = minor % 100;
   return kurus === 0
      ? String(lira)
      : `${lira},${String(kurus).padStart(2, "0")}`;
}

const map: Record<string, string> = {
   ç: "c",
   ğ: "g",
   ı: "i",
   ö: "o",
   ş: "s",
   ü: "u",
};

// "Kırmızı Tişört (M)" -> "kirmizi-tisort-m"
export function slugify(text: string): string {
   return text
      .toLocaleLowerCase("tr-TR")
      .replace(/[çğıöşü]/g, (c) => map[c])
      .replace(/[^a-z0-9]+/g, "-")
      .replace(/^-+|-+$/g, "")
      .slice(0, 300);
}

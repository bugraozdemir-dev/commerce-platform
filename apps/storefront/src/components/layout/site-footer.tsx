import { site } from "@/lib/site";

// Yasal sayfalar (mesafeli satış, gizlilik, iade) hukuk metinleri hazır olunca bağlantı olarak eklenecek.
export function SiteFooter() {
  return (
    <footer className="mt-12 border-t bg-muted/40">
      <div className="mx-auto grid max-w-7xl gap-6 px-4 py-8 text-sm sm:grid-cols-3 sm:px-6">
        <div>
          <p className="font-semibold">{site.name}</p>
          <p className="mt-1 text-muted-foreground">{site.tagline}</p>
        </div>
        <ul className="space-y-1 text-muted-foreground">
          <li>Fiyatlara KDV dahildir</li>
          <li>Kargo ücreti ve süresi ödeme adımında gösterilir</li>
          <li>Güvenli ödeme: kart bilgileriniz bizde saklanmaz</li>
        </ul>
        <p className="text-muted-foreground">
          © {site.name}. Tüm hakları saklıdır.
        </p>
      </div>
    </footer>
  );
}

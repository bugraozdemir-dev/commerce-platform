import Link from "next/link";
import { site } from "@/lib/site";

// Yasal sayfalar şimdilik taslak; hukuk metinleri hazır olunca (gizlilik, iade, KVKK) buraya eklenecek.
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
        <div className="space-y-1">
          <ul className="space-y-1 text-muted-foreground">
            <li>
              <Link href="/yasal/mesafeli-satis" className="hover:underline">
                Mesafeli satış sözleşmesi
              </Link>
            </li>
            <li>
              <Link href="/yasal/uyelik" className="hover:underline">
                Üyelik sözleşmesi
              </Link>
            </li>
          </ul>
          <p className="pt-2 text-muted-foreground">
            © {site.name}. Tüm hakları saklıdır.
          </p>
        </div>
      </div>
    </footer>
  );
}

import Link from "next/link";

export default function NotFound() {
  return (
    <div className="space-y-4 py-16 text-center">
      <h1 className="text-3xl font-bold">Sayfa bulunamadı</h1>
      <p className="text-muted-foreground">
        Aradığınız sayfa kaldırılmış ya da hiç var olmamış olabilir.
      </p>
      <Link
        href="/urunler"
        className="inline-flex h-10 items-center rounded-lg bg-primary px-5 text-primary-foreground"
      >
        Ürünlere göz at
      </Link>
    </div>
  );
}

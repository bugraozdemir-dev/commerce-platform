import type { Metadata } from "next";

export const metadata: Metadata = {
  title: "Ön Bilgilendirme Formu ve Mesafeli Satış Sözleşmesi",
  robots: { index: false },
};

export default function DistanceSalesPage() {
  return (
    <div className="max-w-3xl space-y-4">
      <h1 className="text-2xl font-semibold">
        Ön Bilgilendirme Formu ve Mesafeli Satış Sözleşmesi
      </h1>
      <p
        role="note"
        className="rounded-xl border border-amber-500/50 p-4 text-sm"
      >
        <strong>TASLAK:</strong> Bu sayfa yer tutucudur. Yayına çıkmadan önce
        hukuk danışmanınızın onayladığı gerçek metinle değiştirilmelidir.
        Sözleşme sürümü backend&apos;deki
        <code className="mx-1">app.legal.distance-sales-version</code> ayarıyla
        eşleşmelidir.
      </p>
    </div>
  );
}

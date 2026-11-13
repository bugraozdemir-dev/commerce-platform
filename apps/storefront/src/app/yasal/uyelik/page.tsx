import type { Metadata } from "next";

export const metadata: Metadata = {
  title: "Üyelik sözleşmesi",
  robots: { index: false },
};

export default function MembershipTermsPage() {
  return (
    <div className="max-w-3xl space-y-4">
      <h1 className="text-2xl font-semibold">Üyelik sözleşmesi</h1>
      <p
        role="note"
        className="rounded-xl border border-amber-500/50 p-4 text-sm"
      >
        <strong>TASLAK:</strong> Yer tutucudur. Yayına çıkmadan önce hukuk
        danışmanınızın onayladığı metinle (KVKK aydınlatma ve açık rıza
        metinleri dahil) değiştirilmelidir.
      </p>
    </div>
  );
}

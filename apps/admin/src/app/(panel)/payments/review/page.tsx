import { ReviewQueue } from "@/components/payments/review-queue";

export const metadata = { title: "Ödeme incelemesi" };

export default function PaymentReviewPage() {
   return (
      <div className="space-y-4">
         <h1 className="text-2xl font-semibold">Ödeme incelemesi</h1>
         <p className="text-sm text-muted-foreground">
            Mükerrer, çelişkili ya da uyuşmayan ödemeler burada toplanır. Sistem
            bunlar için para hareketini kendiliğinden yapmaz; kararı siz
            verirsiniz.
         </p>
         <ReviewQueue />
      </div>
   );
}

import { ApiError } from "@/lib/api";

export function QueryError({ error, what }: { error: Error; what: string }) {
   const forbidden = error instanceof ApiError && error.status === 403;
   return (
      <p role="alert" className="text-destructive">
         {forbidden
            ? "Bu sayfa için yetkiniz yok."
            : `${what} yüklenemedi. Lütfen sayfayı yenileyin.`}
      </p>
   );
}

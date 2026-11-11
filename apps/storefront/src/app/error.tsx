"use client";

export default function ErrorPage({
  reset,
}: {
  error: Error;
  reset: () => void;
}) {
  return (
    <div role="alert" className="space-y-4 py-16 text-center">
      <h1 className="text-2xl font-bold">Bir sorun oluştu</h1>
      <p className="text-muted-foreground">
        Sayfa şu anda yüklenemiyor. Lütfen biraz sonra tekrar deneyin.
      </p>
      <button
        type="button"
        onClick={reset}
        className="h-10 rounded-lg bg-primary px-5 text-primary-foreground"
      >
        Tekrar dene
      </button>
    </div>
  );
}

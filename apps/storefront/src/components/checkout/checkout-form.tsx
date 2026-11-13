"use client";

import { useEffect, useState } from "react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import {
  keepPreviousData,
  useMutation,
  useQuery,
  useQueryClient,
} from "@tanstack/react-query";
import { z } from "zod";
import { api, ApiError } from "@/lib/api";
import { formatMinor } from "@/lib/format";
import { rememberOrderToken } from "@/lib/order-token";
import { paymentTarget } from "@/lib/payment";
import { useCart } from "@/hooks/use-cart";
import { useMe } from "@/hooks/use-me";
import type {
  OrderViewData,
  PaymentViewData,
  QuoteView,
  SavedAddress,
} from "@/lib/types";
import { Field, inputClass } from "@/components/form-field";
import { Button } from "@/components/ui/button";

type Mode = "guest" | "saved" | "new";

const EMAIL = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;
const schema = z
  .object({
    mode: z.enum(["guest", "saved", "new"]),
    savedAddressId: z.string(),
    email: z.string(),
    recipientName: z.string(),
    phone: z.string(),
    province: z.string(),
    district: z.string(),
    neighborhood: z.string(),
    addressLine: z.string(),
    postalCode: z.string(),
    accepted: z.boolean(),
  })
  .superRefine((v, ctx) => {
    const bad = (path: string, message: string) =>
      ctx.addIssue({ code: "custom", path: [path], message });
    const email = v.email.trim();
    if (v.mode === "guest" && !(EMAIL.test(email) && /^[!-~]+$/.test(email)))
      bad("email", "Geçerli bir e-posta girin (yalnızca ASCII karakter)");
    if (v.mode === "saved" && !v.savedAddressId)
      bad("savedAddressId", "Bir adres seçin");
    if (v.mode !== "saved") {
      if (v.recipientName.trim().length < 2)
        bad("recipientName", "Ad soyad gerekli");
      if (v.phone.replace(/\D/g, "").length < 10)
        bad("phone", "Geçerli bir cep telefonu girin (örn. 0532 123 45 67)");
      if (!v.province.trim()) bad("province", "İl gerekli");
      if (!v.district.trim()) bad("district", "İlçe gerekli");
      if (v.addressLine.trim().length < 5)
        bad("addressLine", "Açık adres gerekli");
      if (v.postalCode !== "" && !/^[0-9]{5}$/.test(v.postalCode))
        bad("postalCode", "Posta kodu 5 haneli olmalı");
    }
    if (!v.accepted)
      bad("accepted", "Devam etmek için sözleşmeyi kabul etmelisiniz");
  });
type FormValues = z.infer<typeof schema>;

const dayText = (min: number, max: number) =>
  min === max ? `${min} iş günü` : `${min}-${max} iş günü`;

export function CheckoutForm() {
  const router = useRouter();
  const queryClient = useQueryClient();
  const cart = useCart();
  const me = useMe();
  const customer = me.data ?? null;
  const [shippingCode, setShippingCode] = useState<string | undefined>();
  const [couponInput, setCouponInput] = useState("");
  const [coupon, setCoupon] = useState<string | undefined>();
  const [chosen, setChosen] = useState<string | undefined>();
  const [formError, setFormError] = useState<string | null>(null);

  const cartHasItems = (cart.data?.items.length ?? 0) > 0;

  const addresses = useQuery({
    queryKey: ["addresses"],
    queryFn: () => api<SavedAddress[]>("/me/addresses"),
    enabled: !!customer,
  });
  const quote = useQuery({
    queryKey: ["quote", shippingCode ?? "", coupon ?? "", customer?.id ?? ""],
    queryFn: () => {
      const qs = new URLSearchParams();
      if (shippingCode) qs.set("shippingMethod", shippingCode);
      if (coupon) qs.set("coupon", coupon);
      return api<QuoteView>(`/checkout/quote?${qs}`);
    },
    enabled: cartHasItems && !me.isPending,
    placeholderData: keepPreviousData,
  });
  const terms = useQuery({
    queryKey: ["terms"],
    queryFn: () => api<{ distanceSalesVersion: string }>("/checkout/terms"),
    staleTime: 60_000,
  });

  // Adres seçimi: kayıtlı adres (liste varsayılan önce gelir) ya da "new". Misafir her zaman kendi formunu doldurur.
  const selectedId = chosen ?? addresses.data?.[0]?.id ?? "new";
  const mode: Mode = !customer
    ? "guest"
    : selectedId === "new"
      ? "new"
      : "saved";

  const {
    register,
    handleSubmit,
    setValue,
    formState: { errors },
  } = useForm<FormValues>({
    resolver: zodResolver(schema),
    defaultValues: {
      mode: "guest",
      savedAddressId: "",
      email: "",
      recipientName: "",
      phone: "",
      province: "",
      district: "",
      neighborhood: "",
      addressLine: "",
      postalCode: "",
      accepted: false,
    },
  });
  useEffect(() => {
    setValue("mode", mode);
    setValue("savedAddressId", mode === "saved" ? selectedId : "");
  }, [mode, selectedId, setValue]);

  const place = useMutation({
    mutationFn: async (v: FormValues) => {
      const q = quote.data;
      if (!q || !terms.data)
        throw new ApiError(
          0,
          "NOT_READY",
          "Sayfa henüz hazır değil, lütfen tekrar deneyin.",
        );
      const couponCode =
        coupon && q.coupon && q.coupon.status !== "INVALID"
          ? coupon
          : undefined;
      const address = {
        recipientName: v.recipientName.trim(),
        phone: v.phone.trim(),
        province: v.province.trim(),
        district: v.district.trim(),
        neighborhood: v.neighborhood.trim() || null,
        addressLine: v.addressLine.trim(),
        postalCode: v.postalCode || null,
      };
      const session = await api<{ id: string }>("/checkout/sessions", {
        method: "POST",
        body: {
          shippingMethodCode: q.selectedShippingCode,
          ...(v.mode === "guest"
            ? { email: v.email.trim().toLowerCase(), shippingAddress: address }
            : {}),
          ...(v.mode === "new" ? { shippingAddress: address } : {}),
          ...(v.mode === "saved" ? { savedAddressId: v.savedAddressId } : {}),
          couponCode: couponCode ?? null,
          distanceSalesAccepted: v.accepted,
          distanceSalesVersion: terms.data.distanceSalesVersion,
        },
      });
      const confirmed = await api<{
        order: OrderViewData;
        guestAccessToken: string | null;
      }>(`/checkout/sessions/${session.id}/confirm`, { method: "POST" });
      return { ...confirmed, asCustomer: v.mode !== "guest" };
    },
    onSuccess: async ({ order, guestAccessToken, asCustomer }) => {
      queryClient.invalidateQueries({ queryKey: ["cart"] });
      queryClient.removeQueries({ queryKey: ["my-orders"] });
      const orderPage = asCustomer
        ? `/hesap/siparisler/${order.orderNumber}`
        : `/siparis/${order.orderNumber}`;
      if (!asCustomer) {
        if (!guestAccessToken) return router.push("/");
        rememberOrderToken(order.orderNumber, guestAccessToken);
      }
      // Sipariş oluştu (stok ayrıldı). Ödeme başlatılamazsa müşteri sipariş sayfasından yeniden deneyebilir.
      try {
        const key = { "Idempotency-Key": crypto.randomUUID() };
        const payment = asCustomer
          ? await api<PaymentViewData>(
              `/me/orders/${order.orderNumber}/payments`,
              { method: "POST", headers: key },
            )
          : await api<PaymentViewData>("/orders/payments", {
              method: "POST",
              headers: key,
              body: { orderNumber: order.orderNumber, token: guestAccessToken },
            });
        const target = paymentTarget(payment);
        if (target.kind === "redirect")
          return window.location.assign(target.url);
      } catch {
        /* sipariş sayfasında yeniden denenir */
      }
      router.push(orderPage);
    },
    onError: (e) => {
      if (!(e instanceof ApiError))
        return setFormError("Bağlantı hatası. Lütfen tekrar deneyin.");
      const extra = e.fieldErrors
        ? ` ${Object.values(e.fieldErrors).join(" ")}`
        : "";
      if (
        e.code === "PRICE_CHANGED" ||
        e.code === "INSUFFICIENT_STOCK" ||
        e.code === "ITEM_UNAVAILABLE" ||
        e.code === "CART_HAS_ISSUES"
      ) {
        queryClient.invalidateQueries({ queryKey: ["quote"] });
        queryClient.invalidateQueries({ queryKey: ["cart"] });
      }
      if (e.code === "COUPON_INVALID") setCoupon(undefined);
      if (e.code === "TERMS_VERSION_MISMATCH")
        queryClient.invalidateQueries({ queryKey: ["terms"] });
      setFormError(e.message + extra);
    },
  });

  if (cart.isPending || me.isPending)
    return (
      <div className="h-64 animate-pulse rounded-xl bg-muted" aria-hidden />
    );
  if (!cartHasItems) {
    return (
      <div className="space-y-4 rounded-xl border border-dashed p-10 text-center">
        <p className="text-muted-foreground">Sepetiniz boş.</p>
        <Link
          href="/urunler"
          className="inline-flex h-10 items-center rounded-lg bg-primary px-5 text-primary-foreground"
        >
          Alışverişe başla
        </Link>
      </div>
    );
  }
  if (quote.error) {
    const code = quote.error instanceof ApiError ? quote.error.code : "";
    return (
      <p role="alert" className="rounded-xl border p-6">
        {code === "NO_SHIPPING_METHOD"
          ? "Şu anda sipariş alınamıyor. Lütfen daha sonra tekrar deneyin."
          : "Sipariş özeti yüklenemedi."}{" "}
        <Link href="/sepet" className="underline">
          Sepete dön
        </Link>
      </p>
    );
  }

  const q = quote.data;
  const hasIssues = !!q?.hasIssues;
  const addressesLoading = !!customer && addresses.isPending;
  const addressFields = (
    <>
      <div className="grid gap-4 sm:grid-cols-2">
        <Field
          id="recipientName"
          label="Ad soyad"
          error={errors.recipientName?.message}
        >
          <input
            id="recipientName"
            autoComplete="name"
            aria-invalid={!!errors.recipientName}
            className={inputClass}
            {...register("recipientName")}
          />
        </Field>
        <Field id="phone" label="Cep telefonu" error={errors.phone?.message}>
          <input
            id="phone"
            type="tel"
            autoComplete="tel"
            inputMode="tel"
            aria-invalid={!!errors.phone}
            className={inputClass}
            {...register("phone")}
          />
        </Field>
        <Field id="province" label="İl" error={errors.province?.message}>
          <input
            id="province"
            autoComplete="address-level1"
            aria-invalid={!!errors.province}
            className={inputClass}
            {...register("province")}
          />
        </Field>
        <Field id="district" label="İlçe" error={errors.district?.message}>
          <input
            id="district"
            autoComplete="address-level2"
            aria-invalid={!!errors.district}
            className={inputClass}
            {...register("district")}
          />
        </Field>
        <Field
          id="neighborhood"
          label="Mahalle (isteğe bağlı)"
          error={errors.neighborhood?.message}
        >
          <input
            id="neighborhood"
            className={inputClass}
            {...register("neighborhood")}
          />
        </Field>
        <Field
          id="postalCode"
          label="Posta kodu (isteğe bağlı)"
          error={errors.postalCode?.message}
        >
          <input
            id="postalCode"
            inputMode="numeric"
            autoComplete="postal-code"
            aria-invalid={!!errors.postalCode}
            className={inputClass}
            {...register("postalCode")}
          />
        </Field>
      </div>
      <Field
        id="addressLine"
        label="Açık adres"
        error={errors.addressLine?.message}
      >
        <input
          id="addressLine"
          autoComplete="street-address"
          aria-invalid={!!errors.addressLine}
          className={inputClass}
          {...register("addressLine")}
        />
      </Field>
    </>
  );

  return (
    <form
      noValidate
      onSubmit={handleSubmit((v) => {
        setFormError(null);
        place.mutate(v);
      })}
      className="grid gap-8 lg:grid-cols-[1fr_22rem]"
    >
      <div className="space-y-8">
        {customer ? (
          <p className="text-sm text-muted-foreground">
            {customer.email} olarak giriş yaptınız. Sipariş bilgileri bu adrese
            gönderilir.
          </p>
        ) : (
          <section aria-labelledby="s-contact" className="space-y-4">
            <h2 id="s-contact" className="text-lg font-semibold">
              İletişim
            </h2>
            <Field
              id="email"
              label="E-posta"
              error={errors.email?.message}
              hint="Sipariş bilgileri bu adrese gönderilir."
            >
              <input
                id="email"
                type="email"
                autoComplete="email"
                aria-invalid={!!errors.email}
                className={inputClass}
                {...register("email")}
              />
            </Field>
            <p className="text-sm">
              Hesabınız var mı?{" "}
              <Link href="/giris?devam=/odeme" className="underline">
                Giriş yapın
              </Link>
            </p>
          </section>
        )}

        <section aria-labelledby="s-address" className="space-y-4">
          <h2 id="s-address" className="text-lg font-semibold">
            Teslimat adresi
          </h2>
          {customer && (
            <div className="space-y-2">
              {addresses.data?.map((a) => (
                <label
                  key={a.id}
                  className="flex cursor-pointer items-start gap-3 rounded-lg border p-3 has-[:checked]:border-primary has-[:checked]:bg-secondary"
                >
                  <input
                    type="radio"
                    name="address"
                    className="mt-1 size-4"
                    checked={selectedId === a.id}
                    onChange={() => setChosen(a.id)}
                  />
                  <span className="text-sm">
                    <span className="block font-medium">{a.label}</span>
                    <span className="block text-muted-foreground">
                      {a.recipientName} · {a.addressLine}, {a.district} /{" "}
                      {a.province}
                    </span>
                  </span>
                </label>
              ))}
              <label className="flex cursor-pointer items-center gap-3 rounded-lg border p-3 has-[:checked]:border-primary has-[:checked]:bg-secondary">
                <input
                  type="radio"
                  name="address"
                  className="size-4"
                  checked={selectedId === "new"}
                  onChange={() => setChosen("new")}
                />
                <span className="text-sm font-medium">Yeni adres gir</span>
              </label>
              {errors.savedAddressId && (
                <p className="text-sm text-destructive">
                  {errors.savedAddressId.message}
                </p>
              )}
            </div>
          )}
          {mode !== "saved" && addressFields}
          <p className="text-xs text-muted-foreground">
            Fatura adresi teslimat adresiyle aynı olarak düzenlenir.
          </p>
        </section>

        <fieldset className="space-y-3">
          <legend className="text-lg font-semibold">Kargo</legend>
          {q?.shippingOptions.map((o) => (
            <label
              key={o.code}
              className="flex cursor-pointer items-center justify-between gap-3 rounded-lg border p-3 has-[:checked]:border-primary has-[:checked]:bg-secondary"
            >
              <span className="flex items-center gap-3">
                <input
                  type="radio"
                  name="shipping"
                  className="size-4"
                  checked={q.selectedShippingCode === o.code}
                  onChange={() => setShippingCode(o.code)}
                />
                <span>
                  <span className="block font-medium">{o.name}</span>
                  <span className="block text-sm text-muted-foreground">
                    Tahmini teslim:{" "}
                    {dayText(o.estimatedDaysMin, o.estimatedDaysMax)}
                    {!o.free && o.amountToFreeMinor
                      ? ` · ${formatMinor(o.amountToFreeMinor, o.currency)} daha ekleyin, kargo ücretsiz`
                      : ""}
                  </span>
                </span>
              </span>
              <span className="font-semibold">
                {o.free ? "Ücretsiz" : formatMinor(o.feeMinor, o.currency)}
              </span>
            </label>
          ))}
        </fieldset>

        <section aria-labelledby="s-coupon" className="space-y-2">
          <h2 id="s-coupon" className="text-lg font-semibold">
            İndirim kuponu
          </h2>
          <div className="flex gap-2">
            <label htmlFor="coupon" className="sr-only">
              Kupon kodu
            </label>
            <input
              id="coupon"
              value={couponInput}
              onChange={(e) => setCouponInput(e.target.value)}
              placeholder="Kupon kodu"
              className={inputClass}
            />
            <Button
              type="button"
              variant="outline"
              className="h-10"
              disabled={!couponInput.trim()}
              onClick={() => setCoupon(couponInput.trim())}
            >
              Uygula
            </Button>
          </div>
          {q?.coupon && (
            <p
              role="status"
              className={`text-sm ${q.coupon.status === "INVALID" ? "text-destructive" : "text-green-700"}`}
            >
              {q.coupon.message}
            </p>
          )}
        </section>

        <section className="space-y-2">
          <label className="flex items-start gap-2 text-sm">
            <input
              type="checkbox"
              className="mt-0.5 size-4"
              aria-invalid={!!errors.accepted}
              {...register("accepted")}
            />
            <span>
              <Link
                href="/yasal/mesafeli-satis"
                target="_blank"
                className="underline"
              >
                Ön Bilgilendirme Formu ve Mesafeli Satış Sözleşmesi
              </Link>
              &apos;ni okudum, kabul ediyorum.
            </span>
          </label>
          {errors.accepted && (
            <p className="text-sm text-destructive">
              {errors.accepted.message}
            </p>
          )}
        </section>
      </div>

      <aside className="h-fit space-y-4 rounded-xl border p-5 lg:sticky lg:top-32">
        <h2 className="text-lg font-semibold">Sipariş özeti</h2>
        <ul className="space-y-2 text-sm">
          {q?.quote.lines.map((l) => (
            <li key={l.variantId} className="flex justify-between gap-3">
              <span>
                {l.quantity} × {l.productName}
                <span className="block text-muted-foreground">
                  {l.variantName}
                </span>
                {l.issue && (
                  <span className="block text-destructive">
                    Sorunlu: sepeti düzeltin
                  </span>
                )}
              </span>
              <span className="shrink-0">
                {formatMinor(l.unitPriceMinor * l.quantity)}
              </span>
            </li>
          ))}
        </ul>
        {q && (
          <dl className="space-y-1 border-t pt-3 text-sm">
            <div className="flex justify-between">
              <dt>Ara toplam</dt>
              <dd>
                {formatMinor(
                  q.quote.totals.itemsSubtotalMinor,
                  q.quote.totals.currency,
                )}
              </dd>
            </div>
            {q.quote.discounts.map((d) => (
              <div
                key={d.promotionId}
                className="flex justify-between text-green-700"
              >
                <dt>İndirim: {d.name}</dt>
                <dd>
                  -{formatMinor(d.discountMinor, q.quote.totals.currency)}
                </dd>
              </div>
            ))}
            <div className="flex justify-between">
              <dt>Kargo</dt>
              <dd>
                {q.quote.shipping.free
                  ? "Ücretsiz"
                  : formatMinor(
                      q.quote.totals.shippingMinor,
                      q.quote.totals.currency,
                    )}
              </dd>
            </div>
            <div className="flex justify-between border-t pt-2 text-base font-bold">
              <dt>Toplam</dt>
              <dd>
                {formatMinor(
                  q.quote.totals.totalMinor,
                  q.quote.totals.currency,
                )}
              </dd>
            </div>
            <div className="flex justify-between text-xs text-muted-foreground">
              <dt>İçindeki KDV</dt>
              <dd>
                {formatMinor(
                  q.quote.totals.taxIncludedMinor,
                  q.quote.totals.currency,
                )}
              </dd>
            </div>
          </dl>
        )}
        {hasIssues && (
          <p role="alert" className="text-sm text-destructive">
            Sepetinizde sorunlu ürünler var.{" "}
            <Link href="/sepet" className="underline">
              Sepete dönün
            </Link>
            .
          </p>
        )}
        {formError && (
          <p role="alert" className="text-sm text-destructive">
            {formError}
          </p>
        )}
        <Button
          type="submit"
          className="h-11 w-full text-base"
          disabled={
            place.isPending ||
            !q ||
            !terms.data ||
            hasIssues ||
            addressesLoading
          }
        >
          {place.isPending ? "İşleniyor..." : "Siparişi onayla ve öde"}
        </Button>
        <p className="text-xs text-muted-foreground">
          Ödeme için güvenli ödeme sayfasına yönlendirilirsiniz; kart
          bilgileriniz bizde saklanmaz.
        </p>
      </aside>
    </form>
  );
}
